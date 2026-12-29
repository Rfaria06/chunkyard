package chunkyard.core.mod.port;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

import chunkyard.core.mod.Friends;
import chunkyard.core.server.ServerKind;

/** Knows what a mod or plugin says about itself inside of its file. */
public interface JarReader {

    /**
     * Empty if it is nothing that this kind of server could load.
     *
     * @throws IOException if the file cannot be read
     */
    Optional<Label> read(ServerKind kind, InputStream jar) throws IOException;

    /** @param id what the server calls it when it has something to say about it */
    record Label(String id, String name, String number, Friends friends) {
    }
}
