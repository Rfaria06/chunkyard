package chunkyard.bootstrap;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;

import chunkyard.core.server.ServerKind;
import chunkyard.core.server.port.ServerSoftware;
import io.quarkus.test.Mock;

/** The stand-in server takes the place of Paper and Fabric as well. For plugins, it is not ready for the newest version. */
abstract class StandInSoftware implements ServerSoftware {

    private static final Path PROGRAM = Path.of(System.getProperty("stand-in-server"));

    @Mock
    @ApplicationScoped
    static class Paper extends StandInSoftware {

        @Override
        public ServerKind kind() {
            return ServerKind.PAPER;
        }

        @Override
        public Set<String> versions() {
            return Set.of("26.4");
        }

        @Override
        public Build newest(String version) {
            return build("server.jar", "original.jar");
        }
    }

    @Mock
    @ApplicationScoped
    static class Fabric extends StandInSoftware {

        @Override
        public ServerKind kind() {
            return ServerKind.FABRIC;
        }

        @Override
        public Set<String> versions() {
            return Set.of("26.4.1", "26.4");
        }

        @Override
        public Build newest(String version) {
            return build("fabric-server-launch.jar", "server.jar");
        }
    }

    private static Build build(String program, String minecraft) {
        try {
            byte[] content = Files.readAllBytes(PROGRAM);
            String checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
            return new Build("7", minecraft, List.of(new Part(program, "", checksum, content.length)), List.of());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public InputStream download(Part part) {
        try {
            return Files.newInputStream(PROGRAM);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
