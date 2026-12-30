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
import java.util.OptionalInt;

import jakarta.enterprise.context.ApplicationScoped;

import chunkyard.core.server.port.MinecraftReleases;
import io.quarkus.test.Mock;

/** Offers the stand-in server in place of Minecraft, so the tests need neither Mojang nor its licence terms. */
@Mock
@ApplicationScoped
class StandInReleases implements MinecraftReleases {

    private static final Path PROGRAM = Path.of(System.getProperty("stand-in-server"));

    @Override
    public List<String> versions() {
        return List.of("26.4.1", "26.4");
    }

    @Override
    public List<String> unfinished() {
        return List.of("26.5-snapshot-1");
    }

    @Override
    public ServerProgram program(String version) {
        try {
            byte[] program = Files.readAllBytes(PROGRAM);
            String sha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(program));
            return new ServerProgram(PROGRAM.toString(), sha1, program.length, 25);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Friends can join a server of either version with both. */
    @Override
    public OptionalInt protocol(String version) {
        return OptionalInt.of(778);
    }

    @Override
    public InputStream download(ServerProgram program) {
        try {
            return Files.newInputStream(PROGRAM);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
