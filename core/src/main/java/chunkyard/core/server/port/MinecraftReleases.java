package chunkyard.core.server.port;

import java.io.InputStream;
import java.util.List;
import java.util.OptionalInt;

/** Where Minecraft comes from. Every method can throw {@code MINECRAFT_UNREACHABLE}. */
public interface MinecraftReleases {

    /** The names of all finished versions, newest first. */
    List<String> versions();

    ServerProgram program(String version);

    InputStream download(ServerProgram program);

    /**
     * Versions with the same number understand each other, so that people can play together. Empty for the old ones that
     * do not say theirs. Can take a moment when somebody asks for the first time.
     */
    OptionalInt protocol(String version);

    /**
     * @param java the oldest Java version it runs on
     * @param size in bytes
     */
    record ServerProgram(String address, String sha1, long size, int java) {
    }
}
