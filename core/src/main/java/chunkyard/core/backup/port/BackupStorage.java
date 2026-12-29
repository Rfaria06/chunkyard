package chunkyard.core.backup.port;

import java.io.InputStream;
import java.util.Map;
import java.util.function.Supplier;

import chunkyard.core.backup.BackupPlace;

/**
 * A place that keeps things under a name such as {@code files/ab/abcd}, away from the servers. Every method can throw
 * a {@link chunkyard.core.ChunkyardException} with {@code BACKUPS_UNREACHABLE}.
 */
public interface BackupStorage {

    /** The names that begin like this, with the size of what is kept under them in bytes. */
    Map<String, Long> list(String beginning);

    /**
     * Shows up only once it is complete, and replaces what was there before.
     *
     * @param content can be asked for again if the first try fails
     * @throws chunkyard.core.ChunkyardException with {@code DISK_FULL}
     */
    void save(String name, long size, Supplier<InputStream> content);

    /** Has nothing in it if nothing is kept under this name. */
    InputStream open(String name);

    /** Deleting what is not there is fine. */
    void delete(String name);

    BackupPlace place();
}
