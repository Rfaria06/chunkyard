package chunkyard.core.world;

import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.MinecraftVersion;
import chunkyard.core.server.Picture;
import chunkyard.core.server.PropertyFiles;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerFolders.ServerFile;

/**
 * The worlds of every server. Each is a folder inside the server's own, and what Chunkyard knows about it is in a file
 * in there, so it goes wherever the world goes. It checks no permissions, so it is only for the use cases.
 */
public final class WorldShelf {

    /** What Minecraft calls the folder if nobody asks for something else. */
    private static final String FIRST = "world";
    /** Paper keeps the Nether and the End next to a world and not inside, up to Minecraft 1.21. */
    private static final List<String> OTHER_DIMENSIONS = List.of("_nether", "_the_end");
    private static final String NOTES = "chunkyard.properties";
    public static final String NAME = "name";
    private static final String PICTURE = "picture";
    private static final String SEED = "seed";
    /** In front of a game rule as it was when the server last said so. */
    public static final String RULE = "rule.";
    /** In front of a game rule that the world gets as soon as it is open. */
    public static final String WAITING_RULE = "waiting-rule.";

    private final ServerFolders folders;
    private final PropertyFiles files;
    private final ServerProperties properties;

    public WorldShelf(ServerFolders folders, ServerProperties properties) {
        this.folders = folders;
        this.files = new PropertyFiles(folders);
        this.properties = properties;
    }

    /** The one in use first, and then the ones that were played last. */
    List<World> all(Server server) {
        Map<String, Long> sizes = new HashMap<>();
        for (ServerFile file : folders.files(server.id())) {
            sizes.merge(topFolder(file.path()), file.size(), Long::sum);
        }
        String inUse = inUse(server.id());
        return names(server.id()).stream()
                .map(folder -> {
                    Properties notes = notes(server.id(), folder);
                    return new World(WorldId.of(folder), nameOf(server.id(), folder), pictureOf(server, folder, notes),
                            folder.equals(inUse),
                            foldersOf(folder).stream().mapToLong(part -> sizes.getOrDefault(part, 0L)).sum(),
                            level(server.id(), folder).lastPlayed());
                })
                .sorted(Comparator.comparing(World::inUse).reversed()
                        .thenComparing(world -> world.lastPlayed().orElse(Instant.MAX), Comparator.reverseOrder()))
                .toList();
    }

    /** The folder of the world that is open, or will be with the next start. */
    public String inUse(ServerId server) {
        return properties.get(server, "level-name").filter(name -> !name.isEmpty()).orElse(FIRST);
    }

    /** The folders of all worlds, also of one in use that Minecraft has not created yet. */
    public List<String> names(ServerId server) {
        Set<String> found = new TreeSet<>();
        found.add(inUse(server));
        for (ServerFile file : folders.files(server)) {
            String[] parts = file.path().split("/");
            if (parts.length == 2 && (parts[1].equals(LevelFile.NAME) || parts[1].equals(NOTES))) {
                found.add(parts[0]);
            }
        }
        List.copyOf(found).forEach(world -> found.removeAll(foldersOf(world).subList(1, 3)));
        return List.copyOf(found);
    }

    /** First the folder of the world itself. The others are not always there. */
    public static List<String> foldersOf(String world) {
        return Stream.concat(Stream.of(""), OTHER_DIMENSIONS.stream()).map(end -> world + end).toList();
    }

    /** Whether somebody could miss the world that is in use, because Minecraft has created it already. */
    public boolean hasBeenPlayed(ServerId server) {
        return folders.contains(server, inUse(server) + "/" + LevelFile.NAME);
    }

    /** Whether people can call a world like that. */
    public static boolean isName(String text) {
        return ManageWorlds.isName(text);
    }

    /** Empty for the first world, as long as nobody has named it. */
    public Optional<String> nameOf(ServerId server, String folder) {
        return Optional.ofNullable(notes(server, folder).getProperty(NAME))
                .or(() -> folder.equals(FIRST) ? Optional.empty() : Optional.of(folder));
    }

    public String folderOf(ServerId server, WorldId world) {
        return names(server).stream()
                .filter(folder -> WorldId.of(folder).equals(world))
                .findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.WORLD_NOT_FOUND));
    }

    /**
     * Minecraft creates the land when it opens the world for the first time. The game rules people chose are part of a
     * world, but they expect them to stay when they start over.
     */
    synchronized WorldId create(Server server, String name, Optional<String> seed) {
        String folder = freeFolder(server.id(), name);
        Properties notes = new Properties();
        notes.setProperty(NAME, name);
        notes.setProperty(PICTURE, rarestPicture(server).name());
        seed.ifPresent(chosen -> notes.setProperty(SEED, chosen));
        Properties open = notes(server.id(), inUse(server.id()));
        for (String prefix : List.of(RULE, WAITING_RULE)) {
            open.stringPropertyNames().stream()
                    .filter(rule -> rule.startsWith(prefix))
                    .forEach(rule -> notes.setProperty(WAITING_RULE + rule.substring(prefix.length()),
                            open.getProperty(rule)));
        }
        write(server.id(), folder, notes);
        return WorldId.of(folder);
    }

    /** @param name what to call it. Without one, it keeps the name it has */
    WorldId upload(Server server, Optional<String> name, InputStream zip) {
        String folder;
        synchronized (this) {
            folder = freeFolder(server.id(), name.orElse("uploaded"));
        }
        folders.unpackWorld(server.id(), folder, zip);
        LevelFile level = level(server.id(), folder);
        if (isTooNew(level, server)) {
            folders.delete(server.id(), folder);
            throw new ChunkyardException(ErrorCode.WORLD_TOO_NEW);
        }
        Properties notes = notes(server.id(), folder);
        name.or(() -> Optional.ofNullable(notes.getProperty(NAME))).or(level::name)
                .map(String::strip)
                .filter(ManageWorlds::isName)
                .ifPresent(called -> notes.setProperty(NAME, called));
        notes.setProperty(PICTURE, rarestPicture(server).name());
        write(server.id(), folder, notes);
        return WorldId.of(folder);
    }

    /** An older version of Minecraft would break what a newer one has written. */
    private static boolean isTooNew(LevelFile level, Server server) {
        return level.version().filter(MinecraftVersion::isFinished)
                .filter(version -> !new MinecraftVersion(server.version()).isAtLeast(version)).isPresent();
    }

    void rename(ServerId server, WorldId world, String name) {
        note(server, folderOf(server, world), Map.of(NAME, name), Set.of());
    }

    /**
     * Counts from the next start.
     *
     * @throws ChunkyardException with {@code WORLD_TOO_NEW} if it was played before the server went back to an older version
     */
    void use(Server server, WorldId world) {
        String folder = folderOf(server.id(), world);
        if (isTooNew(level(server.id(), folder), server)) {
            throw new ChunkyardException(ErrorCode.WORLD_TOO_NEW);
        }
        properties.change(server.id(), Map.of("level-name", folder,
                // Only matters if the world is new. Minecraft picks a seed if there is none.
                "level-seed", notes(server.id(), folder).getProperty(SEED, "")));
    }

    public void delete(ServerId server, String folder) {
        if (folder.equals(inUse(server))) {
            throw new ChunkyardException(ErrorCode.WORLD_IN_USE);
        }
        foldersOf(folder).forEach(part -> folders.delete(server, part));
    }

    /** What Chunkyard has written down about a world for later. */
    public Optional<String> note(ServerId server, String folder, String name) {
        return Optional.ofNullable(notes(server, folder).getProperty(name));
    }

    /** @param forget the names of what does not count anymore */
    public synchronized void note(ServerId server, String folder, Map<String, String> values, Set<String> forget) {
        Properties notes = notes(server, folder);
        Properties before = new Properties();
        before.putAll(notes);
        notes.keySet().removeAll(forget);
        notes.putAll(values);
        if (!notes.equals(before)) {
            write(server, folder, notes);
        }
    }

    private LevelFile level(ServerId server, String folder) {
        Optional<InputStream> file = folders.open(server, folder + "/" + LevelFile.NAME);
        if (file.isEmpty()) {
            return LevelFile.NOTHING;
        }
        try (InputStream in = file.get()) {
            return LevelFile.read(in);
        } catch (IOException e) {
            // Minecraft may just be writing it, or it is broken. Neither keeps anybody from seeing the world.
            return LevelFile.NOTHING;
        }
    }

    private Picture pictureOf(Server server, String folder, Properties notes) {
        return Arrays.stream(Picture.values())
                .filter(picture -> picture.name().equals(notes.getProperty(PICTURE)))
                .findFirst()
                .orElseGet(() -> folder.equals(FIRST)
                        ? server.picture()
                        : Picture.values()[Math.floorMod(folder.hashCode(), Picture.values().length)]);
    }

    /** So that the worlds of a server are easy to tell apart. */
    private Picture rarestPicture(Server server) {
        List<Picture> taken = names(server.id()).stream()
                .map(folder -> pictureOf(server, folder, notes(server.id(), folder)))
                .toList();
        return Arrays.stream(Picture.values())
                .min(Comparator.comparing(picture -> taken.stream().filter(picture::equals).count()))
                .orElseThrow();
    }

    /** Minecraft and every system can handle these letters in the name of a folder. */
    private String freeFolder(ServerId server, String name) {
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD).toLowerCase(Locale.ROOT)
                .replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        String base = "world-" + (plain.isEmpty() ? "2" : plain);
        String folder = base;
        for (int number = 2; folders.contains(server, folder); number++) {
            folder = base + "-" + number;
        }
        return folder;
    }

    private Properties notes(ServerId server, String folder) {
        return files.read(server, folder + "/" + NOTES);
    }

    private void write(ServerId server, String folder, Properties notes) {
        files.write(server, folder + "/" + NOTES, notes);
    }

    private static String topFolder(String path) {
        int slash = path.indexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }
}
