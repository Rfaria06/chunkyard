package chunkyard.core.backup;

import java.util.Optional;

import chunkyard.core.ErrorCode;

/**
 * Something that does not get better on its own.
 *
 * @param task    the scheduled task it is about, if it is about one
 * @param problem why that task failed, only for {@link Kind#TASK_FAILED}
 */
public record Attention(Kind kind, Optional<ScheduledTask> task, Optional<ErrorCode> problem) {

    public enum Kind {
        TASK_FAILED,
        /** A backup should have been made a while ago and was not. */
        BACKUP_OVERDUE,
        /** One broken disk would take the worlds and their backups. */
        BACKUPS_BESIDE_WORLDS
    }
}
