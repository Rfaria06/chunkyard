package chunkyard.core.server.port;

import java.io.InputStream;
import java.util.List;

/** Where Minecraft comes from. Every method can throw {@code MINECRAFT_UNREACHABLE}. */
public interface MinecraftReleases {

    /** The names of all finished versions, newest first. */
    List<String> versions();

    ServerProgram program(String version);

    InputStream download(ServerProgram program);

    /**
     * @param java the oldest Java version it runs on
     * @param size in bytes
     */
    record ServerProgram(String address, String sha1, long size, int java) {
    }
}
