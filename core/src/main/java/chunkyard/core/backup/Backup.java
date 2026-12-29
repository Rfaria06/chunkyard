package chunkyard.core.backup;

import java.time.Instant;
import java.util.Optional;

import chunkyard.core.server.ServerId;

/**
 * A moment a server can go back to.
 *
 * @param playing  how many people were playing
 * @param madeBy   the name of the person who asked for it, or who went back to another backup right after
 * @param wentTo   the moment the server went back to right after, only for {@link Reason#BEFORE_GOING_BACK}
 * @param name     what somebody called it. A backup with a name is kept until somebody deletes it
 * @param size     of all its files together, in bytes
 * @param damaged  whether some of its files are broken, so that nobody can go back to it
 */
public record Backup(BackupId id, ServerId server, Instant at, Reason reason, int playing, Optional<String> madeBy,
        Optional<Instant> wentTo, Optional<String> name, long size, boolean damaged) {

    public enum Reason {
        /** People played since the backup before it. */
        PLAYED,
        /** Somebody asked for it. */
        ASKED,
        /** Taken so that going back to another backup can be undone. */
        BEFORE_GOING_BACK
    }

    Backup named(Optional<String> name) {
        return new Backup(id, server, at, reason, playing, madeBy, wentTo, name, size, damaged);
    }

    Backup damaged(boolean damaged) {
        return new Backup(id, server, at, reason, playing, madeBy, wentTo, name, size, damaged);
    }

    Backup size(long size) {
        return new Backup(id, server, at, reason, playing, madeBy, wentTo, name, size, damaged);
    }
}
