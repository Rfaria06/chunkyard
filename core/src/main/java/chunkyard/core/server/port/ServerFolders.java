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
     * Saves something of any size. The file only shows up once it is complete.
     *
     * @throws chunkyard.core.ChunkyardException with {@code UPLOAD_BROKEN} or {@code DISK_FULL}
     */
    void save(ServerId server, String path, InputStream content);

    /** Deletes a file, or a folder with everything in it. What is not there needs no deleting. */
    void delete(ServerId server, String path);

    /** Deletes the server's whole folder. The server must not run. */
    void deleteAll(ServerId server);

    /**
     * Unpacks the world out of a zip, wherever in it the world is. The folder only shows up once it is complete.
     *
     * @param folder the name of a folder that does not exist yet
     * @throws chunkyard.core.ChunkyardException with {@code WORLD_MISSING}, {@code UPLOAD_BROKEN} or {@code DISK_FULL}
     */
    void unpackWorld(ServerId server, String folder, InputStream zip);

    /**
     * Unpacks a zip with whatever is in it. The folder only shows up once it is complete.
     *
     * @param folder does not exist yet
     * @throws chunkyard.core.ChunkyardException with {@code UPLOAD_BROKEN} or {@code DISK_FULL}
     */
    void unpack(ServerId server, String folder, InputStream zip);

    /**
     * Opens a zip in the server's folder to look at what is in it.
     *
     * @throws chunkyard.core.ChunkyardException with {@code UPLOAD_BROKEN} if it is none
     */
    Zip openZip(ServerId server, String path);

    /** Every server that has a folder, also if Chunkyard does not know it. */
    List<ServerId> all();

    /** Every file of the server, without links. */
    List<ServerFile> files(ServerId server);

    /** Empty if the file is gone by now. */
    Optional<InputStream> open(ServerId server, String path);

    /** How much room is left on the disk with the servers, in bytes. */
    long freeSpace();

    /** The server must not run until the replacement is closed. */
    Replacement replaceFiles(ServerId server);

    /**
     * @param path     from the server's folder, with a slash between folders
     * @param modified to the millisecond
     */
    record ServerFile(String path, long size, Instant modified) {
    }

    interface Zip extends AutoCloseable {

        /** With a slash between folders, whatever system the zip comes from. */
        List<ServerFile> files();

        /** @param path as in {@link #files} */
        InputStream open(String path);

        @Override
        void close();
    }

    /** Collects new files next to the server's own, so that nothing has changed if one of them cannot be read. */
    interface Replacement extends AutoCloseable {

        /**
         * Can be called for several files at the same time.
         *
         * @throws chunkyard.core.ChunkyardException with {@code DISK_FULL}
         */
        void add(ServerFile file, InputStream content);

        /** Puts the collected files in their place and deletes the others that are given, and what is empty around them. */
        void finish(Collection<String> delete);

        /** Throws away what was collected and not put in its place. */
        @Override
        void close();
    }
}
