package chunkyard.core.backup;

import java.util.Optional;

import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerId;

/**
 * Something that does not get better on its own.
 *
 * @param server  the one it is about, if it is not about all of them
 * @param task    the scheduled task it is about, if it is about one
 * @param problem why that task failed or the server is not running, only for {@link Kind#TASK_FAILED} and
 *                {@link Kind#SERVER_FAILED}
 * @param count   how many updates there are for {@link Kind#UPDATES}, and how many mods or plugins are not ready for
 *                {@link Kind#UPGRADE_WAITING}. Zero if the server's own software is not
 * @param version of Minecraft or of the modpack, if it is about another one
 */
public record Attention(Kind kind, Optional<ServerId> server, Optional<ScheduledTask> task, Optional<ErrorCode> problem,
        int count, Optional<String> version) {

    static Attention to(Kind kind, ScheduledTask task, Optional<ErrorCode> problem) {
        return new Attention(kind, task.server(), Optional.of(task), problem, 0, Optional.empty());
    }

    public enum Kind {
        /** The server should be running and is not. */
        SERVER_FAILED,
        /** There is hardly any room left on the disk with the servers. */
        DISK_LOW,
        TASK_FAILED,
        /** A backup should have been made a while ago and was not. */
        BACKUP_OVERDUE,
        /** One broken disk would take the worlds and their backups. */
        BACKUPS_BESIDE_WORLDS,
        /** The server did not start with its new mods or plugins. */
        MODS_SET_BACK,
        /** There are newer versions of some mods or plugins. */
        UPDATES,
        /** There is a newer version of the modpack of a server. */
        MODPACK_UPDATE,
        /** The server did not start with another version of its modpack, and went back to the one it had. */
        MODPACK_SET_BACK,
        /** The server did not start with another version of Minecraft, and went back to the one it had. */
        UPGRADE_SET_BACK,
        /** There is a newer version of Minecraft, and the server can move to it. */
        UPGRADE_READY,
        /** There is a newer version of Minecraft, but not everything on the server is ready for it. */
        UPGRADE_WAITING;

        /** Everything else is up to the admins. */
        boolean isForHelpers() {
            return this == SERVER_FAILED;
        }
    }
}
