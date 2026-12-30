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
import java.util.Optional;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;

import chunkyard.core.server.ServerKind;
import chunkyard.core.server.port.ServerSoftware;
import io.quarkus.test.Mock;

/**
 * The stand-in server takes the place of Paper, Fabric, NeoForge and Forge as well. For plugins, it is not ready for the
 * newest version. For NeoForge, it is also the installer, which makes another copy of it.
 */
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
        public Set<String> unfinished() {
            return Set.of("26.4.1");
        }

        @Override
        public Build newest(String version) {
            return standIn("server.jar", "original.jar");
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
            return standIn("fabric-server-launch.jar", "server.jar");
        }
    }

    @Mock
    @ApplicationScoped
    static class NeoForge extends StandInSoftware {

        @Override
        public ServerKind kind() {
            return ServerKind.NEOFORGE;
        }

        @Override
        public Set<String> versions() {
            return Set.of("26.4");
        }

        @Override
        public Build newest(String version) {
            Part installer = standIn("installer.jar", "").parts().getFirst();
            return new Build("8", "original.jar", List.of(), List.of(), Optional.of(new Installer(installer,
                    List.of("-jar", "installer.jar", "install", "libraries/made-here.jar"), "Step", 2,
                    List.of("-jar", "libraries/made-here.jar"), List.of("installer.jar"))));
        }
    }

    @Mock
    @ApplicationScoped
    static class Forge extends StandInSoftware {

        @Override
        public ServerKind kind() {
            return ServerKind.FORGE;
        }

        @Override
        public Set<String> versions() {
            return Set.of();
        }

        @Override
        public Build newest(String version) {
            return standIn("server.jar", "original.jar");
        }
    }

    @Override
    public Set<String> unfinished() {
        return Set.of();
    }

    @Override
    public Build build(String version, String name) {
        return newest(version);
    }

    private static Build standIn(String program, String minecraft) {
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
