package chunkyard.core.backup;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import chunkyard.core.backup.Backup.Reason;
import chunkyard.core.backup.Backup.ServerThen;
import chunkyard.core.backup.Backup.UsedWorld;
import chunkyard.core.server.JoinKey;
import chunkyard.core.server.Picture;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.port.ServerFolders.ServerFile;

/**
 * What is stored about a backup besides the content of its files. It is plain text and says everything about the
 * server as well, so the backups are still worth something if Chunkyard and its database are gone.
 *
 * <p>What cannot be understood ends in a {@link RuntimeException}, and only what cannot be read in an
 * {@link IOException}.
 */
record BackupIndex(Backup backup, Map<String, String> server, List<SavedFile> files) {

    private static final String FIRST_LINE = "Chunkyard backup 1";
    private static final String FILES = "files";
    private static final String KIND = "server-kind";
    private static final String VERSION = "server-version";
    private static final String JAVA = "server-java";
    private static final String PLAYED = "server-played";
    private static final String MODPACK = "server-modpack";

    static BackupIndex of(Backup backup, Server server, List<SavedFile> files) {
        Map<String, String> about = new LinkedHashMap<>();
        about.put("server-name", server.name());
        about.put("server-picture", server.picture().name());
        about.put(KIND, server.kind().name());
        about.put(VERSION, server.version());
        about.put(JAVA, String.valueOf(server.java()));
        about.put(PLAYED, String.valueOf(backup.then().played().toMillis()));
        backup.then().modpack().ifPresent(number -> about.put(MODPACK, number));
        about.put("server-memory", String.valueOf(server.memory()));
        about.put("server-port", String.valueOf(server.port()));
        return new BackupIndex(backup, about, files);
    }

    /** The server as it was then, for when the database knows nothing about it anymore. */
    static Server readServer(InputStream stored) throws IOException {
        Map<String, String> about = readAbout(reader(stored));
        Backup backup = backup(about);
        return new Server(backup.server(), about.get("server-name"), Picture.valueOf(about.get("server-picture")),
                backup.then().kind(), backup.then().version(), backup.then().java(),
                Integer.parseInt(about.get("server-memory")), Integer.parseInt(about.get("server-port")), JoinKey.random(), "",
                false, false, Optional.of(backup.at()), backup.then().played());
    }

    byte[] write() {
        StringBuilder text = new StringBuilder(FIRST_LINE).append('\n');
        write(text, "id", backup.id().toString());
        write(text, "server", backup.server().toString());
        write(text, "at", backup.at().toString());
        write(text, "reason", backup.reason().name());
        write(text, "world", backup.world().folder());
        backup.world().name().ifPresent(name -> write(text, "world-name", name));
        write(text, "playing", String.valueOf(backup.playing()));
        backup.madeBy().ifPresent(name -> write(text, "made-by", name));
        backup.wentTo().ifPresent(moment -> write(text, "went-to", moment.toString()));
        backup.name().ifPresent(name -> write(text, "name", name));
        write(text, "size", String.valueOf(backup.size()));
        server.forEach((key, value) -> write(text, key, value));
        write(text, FILES, String.valueOf(files.size()));
        for (SavedFile saved : files) {
            text.append(saved.content()).append(' ')
                    .append(saved.file().size()).append(' ')
                    .append(saved.file().modified().toEpochMilli()).append(' ')
                    .append(oneLine(saved.file().path())).append('\n');
        }
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Only the beginning, which is enough for a list and much shorter than the names of all files. */
    static Backup readBackup(InputStream stored) throws IOException {
        return backup(readAbout(reader(stored)));
    }

    static BackupIndex read(InputStream stored) throws IOException {
        BufferedReader lines = reader(stored);
        Map<String, String> about = readAbout(lines);
        Backup backup = backup(about);
        int count = Integer.parseInt(about.get(FILES));
        List<SavedFile> files = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String[] parts = nextLine(lines).split(" ", 4);
            files.add(new SavedFile(new ServerFile(parts[3].translateEscapes(), Long.parseLong(parts[1]),
                    Instant.ofEpochMilli(Long.parseLong(parts[2]))), parts[0]));
        }
        about.keySet().removeIf(key -> !key.startsWith("server-"));
        return new BackupIndex(backup, about, files);
    }

    private static BufferedReader reader(InputStream stored) {
        return new BufferedReader(new InputStreamReader(stored, StandardCharsets.UTF_8));
    }

    private static Map<String, String> readAbout(BufferedReader lines) throws IOException {
        if (!nextLine(lines).equals(FIRST_LINE)) {
            throw new IllegalArgumentException("This is no backup, or a newer Chunkyard made it");
        }
        Map<String, String> about = new LinkedHashMap<>();
        while (!about.containsKey(FILES)) {
            String[] parts = nextLine(lines).split(" ", 2);
            about.put(parts[0], parts[1].translateEscapes());
        }
        return about;
    }

    private static String nextLine(BufferedReader lines) throws IOException {
        String line = lines.readLine();
        if (line == null) {
            throw new IllegalArgumentException("The end of the backup's index is missing");
        }
        return line;
    }

    private static Backup backup(Map<String, String> about) {
        return new Backup(new BackupId(UUID.fromString(about.get("id"))),
                new ServerId(UUID.fromString(about.get("server"))), Instant.parse(about.get("at")),
                Reason.valueOf(about.get("reason")),
                // The first backups did not say it, because a server only had one world.
                new UsedWorld(about.getOrDefault("world", "world"), Optional.ofNullable(about.get("world-name"))),
                Integer.parseInt(about.get("playing")),
                Optional.ofNullable(about.get("made-by")), Optional.ofNullable(about.get("went-to")).map(Instant::parse),
                Optional.ofNullable(about.get("name")), Long.parseLong(about.get("size")), false,
                // The first ones did not say that either, because there was only the normal game.
                new ServerThen(ServerKind.valueOf(about.getOrDefault(KIND, ServerKind.VANILLA.name())), about.get(VERSION),
                        Integer.parseInt(about.get(JAVA)), Duration.ofMillis(Long.parseLong(about.getOrDefault(PLAYED, "0"))),
                        Optional.ofNullable(about.get(MODPACK))));
    }

    private static void write(StringBuilder text, String key, String value) {
        text.append(key).append(' ').append(oneLine(value)).append('\n');
    }

    /** A mod can give a file any name, also one that looks like the next line. */
    private static String oneLine(String value) {
        return value.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r");
    }
}
