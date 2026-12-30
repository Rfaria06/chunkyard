package chunkyard.core.arrival;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.server.port.ServerFolders.ServerFile;
import chunkyard.core.server.port.ServerFolders.Zip;
import chunkyard.core.world.LevelFile;

/**
 * Makes sense of a zip with a server or a world in it, whoever made it: another server manager, a person who zipped a folder,
 * or Chunkyard itself. Nothing in there says for sure what it is, so all of it follows from the names of the files and from
 * what a few of them say.
 */
final class Arrival {

    /** macOS and Windows add files of their own to a zip. */
    private static final Pattern JUNK = Pattern.compile("(?:.*/)?(?:__MACOSX/.*|\\._[^/]*|\\.DS_Store|Thumbs\\.db|desktop\\.ini)");
    /** Belongs to the computer that the server comes from, or tells what happened there. */
    private static final Pattern LEFT_BEHIND = Pattern.compile(
            "(?:logs|crash-reports|debug|\\.chunkyard)/.*|(?:.*/)?session\\.lock|eula\\.txt");
    /** Chunkyard gets all programs itself, so that nobody has to trust the ones in a zip. */
    private static final Pattern PROGRAMS = Pattern.compile(
            "[^/]*\\.(?:jar|sh|bat|cmd|ps1|exe|log)|(?:libraries|versions|cache|bundler|\\.fabric|\\.mixin\\.out)/.*"
                    + "|user_jvm_args\\.txt|fabric-server-launcher\\.properties|" + ServerPrograms.NOTES.replace(".", "\\."));
    private static final String WORLD = "world";
    /** What servers say about themselves if nobody has written anything there. */
    private static final String USUAL_MESSAGE = "A Minecraft Server";
    private static final Pattern FORMATTING = Pattern.compile("[§&][0-9a-fk-orA-FK-OR]");

    private static final Map<ServerKind, Pattern> SIGNS = Map.of(
            ServerKind.NEOFORGE, Pattern.compile("libraries/net/neoforged/.*|(?:.*/)?neoforge-[^/]*\\.(?:jar|toml)"),
            ServerKind.FORGE, Pattern.compile("libraries/net/minecraftforge/.*|(?:forge|minecraftforge)-[^/]*\\.jar"),
            ServerKind.FABRIC, Pattern.compile("fabric-server[^/]*|\\.fabric/.*|libraries/net/fabricmc/.*|quilt-server[^/]*"),
            ServerKind.PAPER, Pattern.compile("(?:paper|purpur|folia|spigot|craftbukkit|pufferfish)[^/]*\\.(?:jar|yml)|bukkit\\.yml"
                    + "|config/paper-[^/]*\\.yml|plugins/[^/]*\\.jar"));
    /** NeoForge has parts of Forge in it, so it is asked first. */
    private static final List<ServerKind> ORDER = List.of(ServerKind.NEOFORGE, ServerKind.FORGE, ServerKind.FABRIC,
            ServerKind.PAPER);
    private static final Pattern VERSION_IN_NAME = Pattern.compile(
            "(?:versions/|(?:minecraft_server|mojang|paper|purpur|spigot|craftbukkit|forge)[._-])"
                    + "(\\d{1,2}\\.\\d{1,2}(?:\\.\\d{1,2})?)(?:[/.-].*)?");
    private static final int MOST_BYTES = 1 << 20;

    /** Where every file goes, by where it is in the zip. */
    private final Map<String, String> targets = new TreeMap<>();
    private final Map<String, Long> sizes = new HashMap<>();
    private final boolean onlyWorld;
    private final ServerKind kind;
    private final Optional<String> version;
    private final Optional<String> name;
    private final int worlds;
    private final int mods;
    /** The folder of the world that is played, as it is called from now on. */
    private final String world;

    /** @throws ChunkyardException with {@code IMPORT_EMPTY} if there is neither a server nor a world in it */
    Arrival(Zip zip) {
        List<String> paths = new ArrayList<>();
        for (ServerFile file : zip.files()) {
            if (!JUNK.matcher(file.path()).matches()) {
                paths.add(file.path());
                sizes.put(file.path(), file.size());
            }
        }
        Optional<String> server = leastDeep(paths, ServerProperties.FILE);
        Optional<String> firstWorld = leastDeep(paths, LevelFile.NAME);
        if (server.isEmpty() && firstWorld.isEmpty()) {
            throw new ChunkyardException(ErrorCode.IMPORT_EMPTY);
        }
        onlyWorld = server.isEmpty() || firstWorld.isPresent() && depth(firstWorld.get()) < depth(server.get());
        String root = onlyWorld ? firstWorld.orElseThrow() : server.orElseThrow();
        List<String> inside = paths.stream().filter(path -> path.startsWith(root)).map(path -> path.substring(root.length()))
                .toList();
        if (onlyWorld) {
            LevelFile level = level(zip, root + LevelFile.NAME);
            kind = kindFor(level);
            version = level.version();
            name = level.name();
            worlds = 1;
            mods = 0;
            world = WORLD;
            inside.stream().filter(path -> !LEFT_BEHIND.matcher(path).matches())
                    .forEach(path -> targets.put(root + path, WORLD + "/" + path));
            return;
        }
        Properties properties = properties(zip, root + ServerProperties.FILE);
        List<String> worldFolders = inside.stream().filter(path -> path.endsWith("/" + LevelFile.NAME))
                .map(path -> path.substring(0, path.length() - LevelFile.NAME.length() - 1))
                .filter(folder -> !folder.endsWith("_nether") && !folder.endsWith("_the_end"))
                .toList();
        String played = worldFolder(zip, root, worldFolders, properties);
        // Chunkyard only knows worlds right inside of the server's folder.
        world = played.substring(played.lastIndexOf('/') + 1);
        boolean fromHere = inside.contains(ServerPrograms.NOTES);
        inside.stream()
                .filter(path -> !LEFT_BEHIND.matcher(path).matches())
                .filter(path -> fromHere || !PROGRAMS.matcher(path).matches())
                .forEach(path -> targets.put(root + path, path.startsWith(played + "/") || path.startsWith(played + "_")
                        ? world + path.substring(played.length()) : path));
        kind = ORDER.stream().filter(one -> inside.stream().anyMatch(path -> SIGNS.get(one).matcher(path).matches()))
                .findFirst().orElse(ServerKind.VANILLA);
        mods = (int) kind.extras().stream()
                .flatMap(folder -> inside.stream().filter(path -> path.matches(folder + "/[^/]+\\.jar")))
                .count();
        worlds = worldFolders.size();
        LevelFile level = level(zip, root + played + "/" + LevelFile.NAME);
        version = Optional.ofNullable(properties(zip, root + ServerPrograms.NOTES).getProperty(ServerPrograms.MINECRAFT))
                .or(level::version)
                .or(() -> inside.stream().map(VERSION_IN_NAME::matcher).filter(Matcher::matches).map(match -> match.group(1))
                        .findFirst());
        name = Optional.ofNullable(properties.getProperty("motd"))
                .map(message -> FORMATTING.matcher(message).replaceAll("").strip())
                .filter(message -> !message.equals(USUAL_MESSAGE));
    }

    /** The folder with the file that is the least deep, with a slash at the end. Empty for the zip itself. */
    private static Optional<String> leastDeep(List<String> paths, String file) {
        return paths.stream()
                .filter(path -> path.equals(file) || path.endsWith("/" + file))
                .map(path -> path.substring(0, path.length() - file.length()))
                .min(Comparator.comparingLong(Arrival::depth)
                        // Some servers keep the Nether and the End in folders of their own.
                        .thenComparing(folder -> folder.endsWith("_nether/") || folder.endsWith("_the_end/"))
                        .thenComparing(Comparator.naturalOrder()));
    }

    private static long depth(String folder) {
        return folder.chars().filter(c -> c == '/').count();
    }

    /** The one that the server says it plays, or otherwise the one that was played last. */
    private static String worldFolder(Zip zip, String root, List<String> folders, Properties properties) {
        String wanted = properties.getProperty("level-name", WORLD).strip().replaceFirst("^(?:\\./)+", "").replaceFirst("/+$", "");
        if (folders.isEmpty() || folders.contains(wanted)) {
            return wanted.isEmpty() ? WORLD : wanted;
        }
        return folders.stream().max(Comparator.comparing(folder ->
                level(zip, root + folder + "/" + LevelFile.NAME).lastPlayed().map(at -> at.toEpochMilli()).orElse(0L)))
                .orElseThrow();
    }

    /** The world itself only remembers who has opened it. */
    private static ServerKind kindFor(LevelFile level) {
        List<String> brands = level.brands().stream().map(String::toLowerCase).toList();
        return Stream.of(ServerKind.NEOFORGE, ServerKind.FORGE, ServerKind.FABRIC)
                .filter(kind -> brands.stream().anyMatch(brand -> brand.equals(kind.name().toLowerCase())
                        || kind == ServerKind.FABRIC && brand.equals("quilt")))
                .findFirst().orElse(ServerKind.VANILLA);
    }

    private static LevelFile level(Zip zip, String path) {
        if (zip.files().stream().noneMatch(file -> file.path().equals(path))) {
            return LevelFile.NOTHING;
        }
        try (InputStream in = zip.open(path)) {
            return LevelFile.read(in);
        } catch (IOException e) {
            // Some programs write a broken one. Minecraft can often still open the world.
            return LevelFile.NOTHING;
        }
    }

    private static Properties properties(Zip zip, String path) {
        Properties properties = new Properties();
        if (zip.files().stream().anyMatch(file -> file.path().equals(path))) {
            try (InputStream in = zip.open(path)) {
                properties.load(new StringReader(new String(in.readNBytes(MOST_BYTES), StandardCharsets.UTF_8)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (IllegalArgumentException e) {
                properties.clear();
            }
        }
        return properties;
    }

    /** Where every file goes in the folder of the server, by where it is in the zip. */
    Map<String, String> targets() {
        return targets;
    }

    long size() {
        return targets.keySet().stream().mapToLong(sizes::get).sum();
    }

    boolean onlyWorld() {
        return onlyWorld;
    }

    ServerKind kind() {
        return kind;
    }

    Optional<String> version() {
        return version;
    }

    /** What the server or the world was called. */
    Optional<String> name() {
        return name;
    }

    int worlds() {
        return worlds;
    }

    int mods() {
        return mods;
    }

    String world() {
        return world;
    }
}
