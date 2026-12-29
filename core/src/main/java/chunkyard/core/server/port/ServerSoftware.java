package chunkyard.core.server.port;

import java.io.InputStream;
import java.util.List;
import java.util.Set;

import chunkyard.core.server.ServerKind;

/**
 * What makes Minecraft take plugins or mods. There is one for every kind of server except the normal game. Every method
 * can throw {@code SOFTWARE_UNREACHABLE}.
 */
public interface ServerSoftware {

    ServerKind kind();

    /** The versions of Minecraft that it has a finished build for. */
    Set<String> versions();

    /** The newest finished build for a version of Minecraft. */
    Build newest(String version);

    InputStream download(Part part);

    /**
     * @param name      what its makers call it, such as 278 or 0.20.1
     * @param minecraft where it looks for Minecraft's own program in the server's folder
     * @param arguments what Java has to be told
     */
    record Build(String name, String minecraft, List<Part> parts, List<String> arguments) {

        public Build {
            parts = List.copyOf(parts);
            arguments = List.copyOf(arguments);
        }
    }

    /**
     * @param path     where it has to be in the server's folder
     * @param checksum SHA-1, SHA-256 or SHA-512
     * @param size     in bytes, or 0 if the source does not say
     */
    record Part(String path, String address, String checksum, long size) {
    }
}
