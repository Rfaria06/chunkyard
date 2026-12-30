package chunkyard.core.backup;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.world.WorldId;

/**
 * A moment a server can go back to.
 *
 * @param world    the world that was in use
 * @param playing  how many people were playing
 * @param madeBy   the name of the person who asked for it, or who went back to another backup right after
 * @param wentTo   the moment the server went back to right after, only for {@link Reason#BEFORE_GOING_BACK}
 * @param name     what somebody called it. A backup with a name is kept until somebody deletes it
 * @param size     of all its files together, in bytes
 * @param damaged  whether some of its files are broken, so that nobody can go back to it
 * @param then     what the server was like
 */
public record Backup(BackupId id, ServerId server, Instant at, Reason reason, UsedWorld world, int playing,
        Optional<String> madeBy, Optional<Instant> wentTo, Optional<String> name, long size, boolean damaged,
        ServerThen then) {

    public enum Reason {
        /** People played since the backup before it. */
        PLAYED,
        /** Somebody asked for it. */
        ASKED,
        /** Taken so that going back to another backup can be undone. */
        BEFORE_GOING_BACK,
        /** Taken so that the world is not lost. */
        BEFORE_DELETING_WORLD,
        /** Taken so that the server can go back if it does not like its new mods or plugins. */
        BEFORE_CHANGING_MODS,
        /** Taken so that the server can go back to the version of Minecraft that it had. */
        BEFORE_UPGRADE,
        /** Taken so that the server can go back to the version of its modpack that it had. */
        BEFORE_MODPACK_UPDATE,
        /** All that is left of a server in the archive. */
        BEFORE_ARCHIVING
    }

    /**
     * @param version of Minecraft
     * @param modpack which version of its modpack the server had, if it had one
     * @param played  how long somebody had played on the server until then, all in all. Zero in the first backups, which did
     *                not say it
     */
    public record ServerThen(ServerKind kind, String version, int java, Duration played, Optional<String> modpack) {
    }

    /** @param name as it was then, or empty for a first world that nobody had named */
    public record UsedWorld(String folder, Optional<String> name) {

        public WorldId id() {
            return WorldId.of(folder);
        }
    }

    Backup named(Optional<String> name) {
        return new Backup(id, server, at, reason, world, playing, madeBy, wentTo, name, size, damaged, then);
    }

    Backup damaged(boolean damaged) {
        return new Backup(id, server, at, reason, world, playing, madeBy, wentTo, name, size, damaged, then);
    }

    Backup size(long size) {
        return new Backup(id, server, at, reason, world, playing, madeBy, wentTo, name, size, damaged, then);
    }
}
