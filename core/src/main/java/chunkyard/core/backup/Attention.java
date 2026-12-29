package chunkyard.core.backup;

import java.util.Optional;

import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerId;

/**
 * Something that does not get better on its own.
 *
 * @param server  the one it is about, if it is not about all of them
 * @param task    the scheduled task it is about, if it is about one
 * @param problem why that task failed, only for {@link Kind#TASK_FAILED}
 * @param count   how many updates there are, only for {@link Kind#UPDATES}
 */
public record Attention(Kind kind, Optional<ServerId> server, Optional<ScheduledTask> task, Optional<ErrorCode> problem,
        int count) {

    static Attention to(Kind kind, ScheduledTask task, Optional<ErrorCode> problem) {
        return new Attention(kind, task.server(), Optional.of(task), problem, 0);
    }

    public enum Kind {
        TASK_FAILED,
        /** A backup should have been made a while ago and was not. */
        BACKUP_OVERDUE,
        /** One broken disk would take the worlds and their backups. */
        BACKUPS_BESIDE_WORLDS,
        /** The server did not start with its new mods or plugins. */
        MODS_SET_BACK,
        /** There are newer versions of some mods or plugins. */
        UPDATES
    }
}
