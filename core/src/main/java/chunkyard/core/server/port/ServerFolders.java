package chunkyard.core.server.port;

import java.io.InputStream;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import chunkyard.core.server.ServerId;

/**
 * Every server has a folder of its own, with its world, its settings and the program itself. Mods can put anything
 * in there, so a link is never followed.
 */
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

    /** Deletes a file, or a folder with everything in it. What is not there needs no deleting. */
    void delete(ServerId server, String path);

    /**
     * Unpacks the world out of a zip, wherever in it the world is. The folder only shows up once it is complete.
     *
     * @param folder the name of a folder that does not exist yet
     * @throws chunkyard.core.ChunkyardException with {@code WORLD_MISSING}, {@code UPLOAD_BROKEN} or {@code DISK_FULL}
     */
    void unpackWorld(ServerId server, String folder, InputStream zip);

    /** Every file of the server, without links. */
    List<ServerFile> files(ServerId server);

    /** Empty if the file is gone by now. */
    Optional<InputStream> open(ServerId server, String path);

    /** The server must not run until the replacement is closed. */
    Replacement replaceFiles(ServerId server);

    /**
     * @param path     from the server's folder, with a slash between folders
     * @param modified to the millisecond
     */
    record ServerFile(String path, long size, Instant modified) {
    }

    /** Collects new files next to the server's own, so that nothing has changed if one of them cannot be read. */
    interface Replacement extends AutoCloseable {

        /** @throws chunkyard.core.ChunkyardException with {@code DISK_FULL} */
        void add(ServerFile file, InputStream content);

        /** Puts the collected files in their place and deletes the others that are given. */
        void finish(Collection<String> delete);

        /** Throws away what was collected and not put in its place. */
        @Override
        void close();
    }
}
