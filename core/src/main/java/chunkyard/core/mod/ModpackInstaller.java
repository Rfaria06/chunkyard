package chunkyard.core.mod;

import java.io.IOException;
import java.io.InputStream;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.ModpackContent.Item;
import chunkyard.core.mod.ModpackMove.NewFile;
import chunkyard.core.mod.port.JarReader.Label;
import chunkyard.core.mod.port.ModCatalog.Target;
import chunkyard.core.mod.port.ModpackCatalog;
import chunkyard.core.server.CheckedDownload;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerFolders.ServerFile;
import chunkyard.core.world.WorldShelf;

/**
 * Works out what a version of a modpack brings to a server. Modpacks are made for the game of a player, so not everything
 * in them is good for a server. Until {@link ModChanges} carries it out, the server stays as it is.
 */
public final class ModpackInstaller {

    private static final Logger LOG = System.getLogger(ModpackInstaller.class.getName());

    private static final String UNPACKED = ".chunkyard/modpack";
    private static final Pattern MOD = Pattern.compile("mods/[^/]+\\.jar");

    /** Only a player sees or hears it, or it belongs to one of them. */
    private static final Pattern FOR_PLAYERS = Pattern.compile(
            "(?:resourcepacks|shaderpacks|saves|screenshots)/.*|options[^/]*\\.txt|servers\\.dat");
    /** What only Chunkyard, Minecraft or the people of a server may write. A modpack could make somebody an operator. */
    private static final Pattern NOT_ITS_BUSINESS = Pattern.compile(
            "(?:\\..*|chunkyard[^/]*|libraries/.*|versions/.*|logs/.*|crash-reports/.*|[^/]*\\.jar|eula\\.txt|usercache\\.json"
                    + "|(?:whitelist|ops|banned-players|banned-ips)\\.json)");
    /** What a modpack may decide in server.properties. All of it is about how the world is and plays. */
    private static final Set<String> SETTINGS = Set.of("allow-flight", "allow-nether", "difficulty", "enable-command-block",
            "gamemode", "generate-structures", "generator-settings", "hardcore", "initial-disabled-packs",
            "initial-enabled-packs", "level-seed", "level-type", "max-tick-time", "max-world-size", "pvp",
            "simulation-distance", "spawn-animals", "spawn-monsters", "spawn-npcs", "spawn-protection", "view-distance");

    private final ModpackCatalogs catalogs;
    private final ModCatalogs mods;
    private final ModShelf shelf;
    private final ServerPrograms programs;
    private final ServerFolders folders;
    private final WorldShelf worlds;

    public ModpackInstaller(ModpackCatalogs catalogs, ModCatalogs mods, ModShelf shelf, ServerPrograms programs,
            ServerFolders folders, WorldShelf worlds) {
        this.catalogs = catalogs;
        this.mods = mods;
        this.shelf = shelf;
        this.programs = programs;
        this.folders = folders;
        this.worlds = worlds;
    }

    ModpackMove prepare(Server server, ModpackWish wish, IntConsumer progress) {
        return prepare(server, catalogs.release(wish.source(), wish.project(), wish.release()), progress);
    }

    /**
     * Downloads the modpack, but not yet what it wants to have downloaded one by one.
     *
     * @param progress hears how much of it was downloaded, in percent
     * @throws ChunkyardException with {@code MODPACK_FILES_MISSING} if somebody has to bring some of them first
     */
    ModpackMove prepare(Server server, ModpackRelease release, IntConsumer progress) {
        ModpackCatalog catalog = catalogs.of(release.source());
        ModpackContent content = catalog.look(release);
        if (!missing(server.id(), content).isEmpty()) {
            throw new ChunkyardException(ErrorCode.MODPACK_FILES_MISSING);
        }
        unpack(server.id(), catalog, release, progress);
        Map<String, NewFile> files = collect(server.id(), catalog, content);
        Server next = server.madeOf(content.kind(), content.minecraft(), programs.java(content.minecraft()));
        Map<String, String> settings = settings(files.remove(ServerProperties.FILE));
        List<Mod> leftOut = new ArrayList<>();
        List<Mod> packed = sortMods(next, files, content, leftOut);
        Map<String, Supplier<InputStream>> jars = new HashMap<>();
        packed.forEach(mod -> jars.put(mod.file(), files.get("mods/" + mod.file()).source()));
        files.keySet().removeIf(path -> MOD.matcher(path).matches());
        Optional<Modpack> before = shelf.modpack(server.id());
        Map<String, String> everything = new HashMap<>();
        files.forEach((path, file) -> everything.put(path, file.checksum()));
        packed.forEach(mod -> everything.put("mods/" + mod.file(), mod.sha1()));
        Map<String, NewFile> different = new TreeMap<>(files);
        // What the modpack did not change stays as it is, because somebody may have changed or deleted it on purpose.
        before.ifPresent(old -> different.entrySet()
                .removeIf(file -> file.getValue().checksum().equals(old.files().get(file.getKey()))));
        Set<String> gone = new HashSet<>(before.map(old -> old.files().keySet()).orElse(Set.of()));
        gone.removeAll(everything.keySet());
        gone.removeIf(path -> MOD.matcher(path).matches());
        return new ModpackMove(next, content.build(),
                new Modpack(release.source(), release.project(), release.id(), content.name(), content.number(),
                        release.page(), everything, leftOut),
                changes(server, next, packed), jars, different, gone, settings);
    }

    /** What somebody still has to download by hand. */
    List<Item> missing(ServerId server, ModpackContent content) {
        return content.missing().stream().filter(item -> shelf.sha1OfBrought(server, item.file())
                .filter(item.checksum()::equalsIgnoreCase).isEmpty()).toList();
    }

    private void unpack(ServerId server, ModpackCatalog catalog, ModpackRelease release, IntConsumer progress) {
        folders.delete(server, UNPACKED);
        long[] fetched = new long[1];
        progress.accept(0);
        try (InputStream zip = new CheckedDownload(catalog.download(release), release.checksum(), read -> {
            fetched[0] += read;
            progress.accept((int) Math.min(100, fetched[0] * 100 / Math.max(1, release.size())));
        })) {
            folders.unpack(server, UNPACKED, zip);
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED, e);
        } catch (ChunkyardException e) {
            throw e.code() == ErrorCode.UPLOAD_BROKEN ? new ChunkyardException(ErrorCode.DOWNLOAD_FAILED, e) : e;
        }
    }

    /** Nobody needs what was unpacked anymore. */
    void tidyUp(ServerId server) {
        folders.delete(server, UNPACKED);
    }

    /** Everything that is good for a server, by where it belongs. */
    private Map<String, NewFile> collect(ServerId server, ModpackCatalog catalog, ModpackContent content) {
        Map<String, NewFile> files = new TreeMap<>();
        for (Item item : content.items()) {
            if (item.forServers() && isWelcome(server, item.path())) {
                files.put(item.path(), new NewFile(item.checksum(), item.size(), () -> item.address().isPresent()
                        ? catalog.download(item)
                        : shelf.brought(server, item.file())
                                .orElseThrow(() -> new ChunkyardException(ErrorCode.MODPACK_FILES_MISSING))));
            }
        }
        List<ServerFile> unpacked = folders.files(server);
        for (String folder : content.folders()) {
            String start = UNPACKED + "/" + folder + "/";
            for (ServerFile file : unpacked) {
                String path = file.path().startsWith(start) ? file.path().substring(start.length()) : "";
                if (isWelcome(server, path)) {
                    files.put(path, new NewFile(shelf.sha1(server, file.path()).orElseThrow(), file.size(),
                            () -> folders.open(server, file.path()).orElseThrow()));
                }
            }
        }
        return files;
    }

    /** A world that somebody has played never comes from a modpack. */
    private boolean isWelcome(ServerId server, String path) {
        boolean leadsAway = path.isEmpty() || path.startsWith("/") || path.contains("\\") || path.contains(":")
                || List.of(path.split("/")).contains("..");
        boolean inWorld = path.startsWith(worlds.inUse(server) + "/") && worlds.hasBeenPlayed(server);
        return !leadsAway && !inWorld && !FOR_PLAYERS.matcher(path).matches() && !NOT_ITS_BUSINESS.matcher(path).matches();
    }

    private static Map<String, String> settings(NewFile file) {
        // Machines and magic often lift people up, and Minecraft would throw them out for that.
        Map<String, String> settings = new HashMap<>(Map.of("allow-flight", "true"));
        if (file == null) {
            return settings;
        }
        Properties wanted = new Properties();
        try (InputStream in = file.source().get()) {
            wanted.load(in);
        } catch (IOException | IllegalArgumentException e) {
            LOG.log(Level.WARNING, "Nobody can read the server.properties of a modpack", e);
        }
        SETTINGS.stream().filter(wanted::containsKey).forEach(name -> settings.put(name, wanted.getProperty(name)));
        return settings;
    }

    /**
     * Finds out what the mods are, because many modpacks do not say which ones only do something in the game of a player.
     *
     * @param leftOut gets those mods
     */
    private List<Mod> sortMods(Server next, Map<String, NewFile> files, ModpackContent content, List<Mod> leftOut) {
        Map<String, NewFile> jars = files.entrySet().stream().filter(file -> MOD.matcher(file.getKey()).matches())
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (one, _) -> one, TreeMap::new));
        List<Item> forPlayers = content.items().stream()
                .filter(item -> !item.forServers() && MOD.matcher(item.path()).matches()).toList();
        Map<String, Release> known = recognise(next, Stream.concat(jars.values().stream().map(NewFile::checksum),
                forPlayers.stream().map(Item::checksum)).distinct().toList());
        List<Mod> packed = new ArrayList<>();
        jars.forEach((path, jar) -> {
            Mod mod = describe(next, path, jar, Optional.ofNullable(known.get(jar.checksum())));
            (mod.friends() == Friends.ONLY_THEY_USE_IT ? leftOut : packed).add(mod);
        });
        // Some of them are needed by others all the same.
        Optional<Mod> needed;
        do {
            needed = leftOut.stream().filter(mod -> packed.stream().anyMatch(other -> other.needs(mod))).findFirst();
            needed.ifPresent(mod -> {
                leftOut.remove(mod);
                packed.add(mod);
            });
        } while (needed.isPresent());
        // The makers of the modpack should know, so these only come along if the server asks for them.
        forPlayers.stream().filter(item -> known.containsKey(item.checksum()))
                .forEach(item -> leftOut.add(Mod.of(known.get(item.checksum()), item.file(), false).packed(true)));
        packed.sort(Comparator.comparing(Mod::file));
        return packed;
    }

    private Map<String, Release> recognise(Server next, List<String> checksums) {
        try {
            return checksums.isEmpty() ? Map.of() : mods.recognise(next.kind(), checksums);
        } catch (ChunkyardException e) {
            // Then a mod that a server cannot load is only noticed when it starts.
            LOG.log(Level.WARNING, "Could not find out what the mods of a modpack are", e);
            return Map.of();
        }
    }

    private Mod describe(Server next, String path, NewFile jar, Optional<Release> release) {
        String file = path.substring(path.lastIndexOf('/') + 1);
        if (release.isPresent()) {
            return Mod.of(release.get(), file, false).packed(true);
        }
        Label label = folders.files(next.id()).stream()
                .map(ServerFile::path)
                .filter(there -> there.startsWith(UNPACKED + "/") && there.endsWith("/" + path))
                .findFirst()
                .flatMap(there -> shelf.label(next, there))
                .orElseGet(() -> new Label("", file.replaceFirst("\\.jar$", ""), "", Friends.NEED_IT));
        return Mod.unknown(label, file, jar.checksum(), jar.size()).packed(true);
    }

    /** What becomes of the mods that the server has. The ones somebody has added follow the modpack, if they can. */
    private Changes changes(Server server, Server next, List<Mod> packed) {
        List<Mod> installed = shelf.installed(server);
        Changes waiting = shelf.changes(server.id());
        Map<String, Optional<Mod>> wishes = new LinkedHashMap<>();
        Set<Mod> left = new HashSet<>(packed);
        for (Mod mod : installed.stream().filter(Mod::packed).toList()) {
            boolean on = waiting.wishes().getOrDefault(mod.file(), Optional.of(mod)).filter(Mod::on).isPresent();
            Optional<Mod> after = packed.stream().filter(mod::isSameAs).findFirst();
            after.ifPresent(left::remove);
            wishes.put(mod.file(), after.map(newer -> newer.on(on)));
        }
        left.stream().sorted(Comparator.comparing(Mod::file)).forEach(mod -> wishes.put(mod.file(), Optional.of(mod)));

        List<Mod> own = installed.stream().filter(mod -> !mod.packed()).toList();
        Map<String, Optional<Mod>> wanted = new LinkedHashMap<>(waiting.wishes());
        installed.stream().filter(Mod::packed).map(Mod::file).forEach(wanted::remove);
        Changes ownWaiting = new Changes(wanted, false, Optional.empty(), false);
        for (Mod mod : ownWaiting.madeTo(own)) {
            if (packed.stream().anyMatch(mod::isSameAs)) {
                // The modpack has it by now.
                ownWaiting = ownWaiting.with(ownWaiting.fileBefore(mod.file()), Optional.empty(), own);
            }
        }
        // They can count on everything that the modpack brings along.
        List<Mod> together = Stream.concat(own.stream(), packed.stream()).toList();
        Target target = Target.of(next);
        ModPlan plan = new ModPlan(mods, target, together, ownWaiting);
        List<Release> releases = plan.mods().stream().filter(mod -> !mod.packed())
                .flatMap(mod -> mod.release().stream()).toList();
        if (!releases.isEmpty() && !target.equals(Target.of(server))) {
            plan.move(mods.fitting(target, releases));
        }
        plan.changes().wishes().entrySet().stream()
                .filter(wish -> packed.stream().noneMatch(mod -> mod.file().equals(wish.getKey())))
                .forEach(wish -> wishes.put(wish.getKey(), wish.getValue()));
        return new Changes(wishes, false, waiting.by(), false);
    }
}
