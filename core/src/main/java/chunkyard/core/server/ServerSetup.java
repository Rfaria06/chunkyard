package chunkyard.core.server;

import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Properties;
import java.util.function.IntConsumer;

import chunkyard.core.server.port.MinecraftReleases;
import chunkyard.core.server.port.MinecraftReleases.ServerProgram;
import chunkyard.core.server.port.ServerFolders;

/** Puts everything a server needs into its folder. What is there already is left alone, so it can run every time. */
final class ServerSetup {

    static final String PROGRAM = "server.jar";
    private static final String SETTINGS = "server.properties";
    private static final int USUAL_MAX_PLAYERS = 20;

    private final MinecraftReleases releases;
    private final ServerFolders folders;

    ServerSetup(MinecraftReleases releases, ServerFolders folders) {
        this.releases = releases;
        this.folders = folders;
    }

    void prepare(Server server, IntConsumer progress) {
        if (!folders.contains(server.id(), PROGRAM)) {
            ServerProgram program = releases.program(server.version());
            try (InputStream download = new Counting(releases.download(program), program.size(), progress)) {
                folders.save(server.id(), PROGRAM, download, program.sha1());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        if (JavaChoice.needsOwnLogging(server)) {
            folders.write(server.id(), JavaChoice.loggingFile(), resource(JavaChoice.loggingFile()));
        }
        if (!folders.contains(server.id(), SETTINGS)) {
            folders.write(server.id(), SETTINGS, firstSettings(server));
        }
        // Nobody can create a server without accepting the licence terms, see CreateServer.
        folders.write(server.id(), "eula.txt", "eula=true\n");
    }

    /** Nobody knows the port of a server that never ran, so it can still get another one. */
    boolean hasRunBefore(Server server) {
        return folders.contains(server.id(), "logs");
    }

    int maxPlayers(Server server) {
        return folders.read(server.id(), SETTINGS)
                .flatMap(settings -> Optional.ofNullable(parse(settings).getProperty("max-players")))
                .filter(value -> value.strip().matches("\\d{1,9}"))
                .map(value -> Integer.parseInt(value.strip()))
                .orElse(USUAL_MAX_PLAYERS);
    }

    /** Only what differs from Minecraft's own defaults. The server adds all other settings when it first starts. */
    private static String firstSettings(Server server) {
        Properties settings = new Properties();
        settings.setProperty("motd", server.name());
        settings.setProperty("white-list", "true");
        settings.setProperty("enforce-whitelist", "true");
        ByteArrayOutputStream written = new ByteArrayOutputStream();
        try {
            // Into a stream and not a writer, because only that escapes letters old servers cannot read.
            settings.store(written, null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return written.toString(StandardCharsets.ISO_8859_1);
    }

    private static Properties parse(String settings) {
        Properties parsed = new Properties();
        try {
            parsed.load(new StringReader(settings));
        } catch (IOException | IllegalArgumentException e) {
            // Somebody edited the file by hand and broke it. Minecraft falls back to its defaults then, too.
            parsed.clear();
        }
        return parsed;
    }

    private static String resource(String name) {
        try (InputStream resource = ServerSetup.class.getResourceAsStream(name)) {
            return new String(resource.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static final class Counting extends FilterInputStream {

        private final long size;
        private final IntConsumer progress;
        private long count;

        Counting(InputStream in, long size, IntConsumer progress) {
            super(in);
            this.size = size;
            this.progress = progress;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = super.read(buffer, offset, length);
            if (read > 0) {
                count += read;
                progress.accept((int) Math.min(100, count * 100 / size));
            }
            return read;
        }
    }
}
