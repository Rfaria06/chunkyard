package chunkyard.core.server.port;

import java.io.InputStream;
import java.util.Optional;

import chunkyard.core.server.ServerId;

/** Every server has a folder of its own, with its world, its settings and the program itself. */
public interface ServerFolders {

    boolean contains(ServerId server, String path);

    Optional<String> read(ServerId server, String path);

    void write(ServerId server, String path, String content);

    /**
     * Saves a download. The file only shows up once it is complete and has the expected checksum.
     *
     * @throws chunkyard.core.ChunkyardException with {@code DOWNLOAD_FAILED} if it is broken or stops halfway
     */
    void save(ServerId server, String path, InputStream content, String sha1);
}
