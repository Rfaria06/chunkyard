package chunkyard.core.file;

import java.time.Instant;

/**
 * Something in a folder of a server.
 *
 * @param path  from the server's folder, with a slash between folders
 * @param files how many are in the folder and all folders below, only for {@link Kind#FOLDER}
 * @param size  in bytes, for a folder of everything in it
 */
public record Entry(String path, Kind kind, int files, long size, Instant modified) {

    public enum Kind {
        FOLDER,
        /** Can be opened and changed. */
        TEXT,
        /** Can be opened and not changed, because Chunkyard or the server writes it. */
        READ_ONLY,
        /** Can only be downloaded. */
        OTHER
    }
}
