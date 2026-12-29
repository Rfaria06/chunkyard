package chunkyard.core.server;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;

import chunkyard.core.server.port.MinecraftReleases;
import chunkyard.core.server.port.MinecraftReleases.ServerProgram;
import chunkyard.core.server.port.ServerControl;
import chunkyard.core.server.port.ServerFolders;

/** Puts everything a server needs into its folder. What is there already is left alone, so it runs before every start. */
final class ServerSetup {

    static final String PROGRAM = "server.jar";
    /** Minecraft does not start with any other. */
    private static final Pattern SECRET = Pattern.compile("[A-Za-z0-9]{40}");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int USUAL_MAX_PLAYERS = 20;

    private final MinecraftReleases releases;
    private final ServerFolders folders;
    private final ServerProperties properties;

    ServerSetup(MinecraftReleases releases, ServerFolders folders, ServerProperties properties) {
        this.releases = releases;
        this.folders = folders;
        this.properties = properties;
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
        Map<String, String> needed = new HashMap<>();
        if (!folders.contains(server.id(), ServerProperties.FILE)) {
            needed.putAll(firstSettings(server));
        }
        if (ServerControl.isIn(server)) {
            needed.putAll(controlSettings(server));
        }
        properties.prepareStart(server.id(), needed);
        // Nobody can create a server without accepting the licence terms, see CreateServer.
        folders.write(server.id(), "eula.txt", "eula=true\n");
    }

    /** Nobody knows the port of a server that never ran, so it can still get another one. */
    boolean hasRunBefore(Server server) {
        return folders.contains(server.id(), "logs");
    }

    int maxPlayers(Server server) {
        return properties.get(server.id(), "max-players")
                .filter(value -> value.matches("\\d{1,9}"))
                .map(Integer::parseInt)
                .orElse(USUAL_MAX_PLAYERS);
    }

    /** Only what differs from Minecraft's own defaults. The server adds all other settings when it first starts. */
    private Map<String, String> firstSettings(Server server) {
        Map<String, String> first = new HashMap<>(
                Map.of("motd", server.name(), "white-list", "true", "enforce-whitelist", "true"));
        // Somebody can already have changed them while Minecraft was being downloaded.
        first.keySet().removeIf(name -> properties.isWaiting(server.id(), name));
        return first;
    }

    private Map<String, String> controlSettings(Server server) {
        String secret = properties.get(server.id(), ServerProperties.CONTROL_SECRET)
                .filter(known -> SECRET.matcher(known).matches())
                .orElseGet(ServerSetup::newSecret);
        return Map.of(ServerProperties.CONTROL, "true",
                // Only programs that run together with the server get there, so nobody can listen in either.
                "management-server-host", "localhost",
                "management-server-port", String.valueOf(ServerControl.PORT),
                "management-server-tls-enabled", "false",
                ServerProperties.CONTROL_SECRET, secret);
    }

    private static String newSecret() {
        byte[] bytes = new byte[20];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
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
