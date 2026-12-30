package chunkyard.core.activity;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import chunkyard.core.server.ServerId;

/**
 * Something that somebody or Chunkyard did, or that happened on a server.
 *
 * @param by         the name of the person or player. Empty if nobody asked for it
 * @param server     empty if it is about Chunkyard itself. The server can be gone by now
 * @param serverName what the server was called then
 * @param about      what it happened to, such as the name of a player or of a mod. Empty if the rest says it all
 * @param before     what it was, if something changed from one thing to another
 * @param after      what it became then
 * @param target     what somebody has to name to take it back
 */
public record Activity(UUID id, Instant at, What what, Optional<String> by, Optional<ServerId> server,
        Optional<String> serverName, String about, String before, String after, Optional<UUID> target) {

    public enum Topic {
        CHANGES, PLAYERS, BACKUPS
    }

    /** The names never change, because the ones that were written down stay. */
    public enum What {
        SERVER_CREATED(Topic.CHANGES),
        SERVER_IMPORTED(Topic.CHANGES),
        SERVER_ARCHIVED(Topic.CHANGES),
        SERVER_BROUGHT_BACK(Topic.CHANGES),
        SERVER_DELETED(Topic.CHANGES),
        STARTED(Topic.CHANGES),
        STOPPED(Topic.CHANGES),
        RESTARTED(Topic.CHANGES),
        /** It ended on its own, or did not get online. What happened to it is the code of the problem. */
        FAILED(Topic.CHANGES),
        COMMAND_TYPED(Topic.CHANGES),
        SETTING_CHANGED(Topic.CHANGES),
        WORLD_CREATED(Topic.CHANGES),
        WORLD_UPLOADED(Topic.CHANGES),
        WORLD_RENAMED(Topic.CHANGES),
        WORLD_USED(Topic.CHANGES),
        WORLD_DELETED(Topic.CHANGES),
        MOD_ADDED(Topic.CHANGES),
        MOD_UPDATED(Topic.CHANGES),
        MODS_UPDATED(Topic.CHANGES),
        MOD_REMOVED(Topic.CHANGES),
        MOD_TURNED_ON(Topic.CHANGES),
        MOD_TURNED_OFF(Topic.CHANGES),
        /** The server did not start with a change, so it got back what it had. */
        CHANGE_TAKEN_BACK(Topic.CHANGES),
        UPGRADED(Topic.CHANGES),
        UNFINISHED_WANTED(Topic.CHANGES),
        UNFINISHED_UNWANTED(Topic.CHANGES),
        MODPACK_UPDATED(Topic.CHANGES),
        FILE_CHANGED(Topic.CHANGES),
        FILE_UPLOADED(Topic.CHANGES),
        FILE_DELETED(Topic.CHANGES),
        JOIN_LINK_RENEWED(Topic.CHANGES),
        HELPER_ADDED(Topic.CHANGES),
        HELPER_REMOVED(Topic.CHANGES),
        SOURCE_CONNECTED(Topic.CHANGES),
        SOURCE_DISCONNECTED(Topic.CHANGES),

        JOINED(Topic.PLAYERS),
        LEFT(Topic.PLAYERS),
        PLAYER_ADDED(Topic.PLAYERS),
        PLAYER_REMOVED(Topic.PLAYERS),
        ROLE_CHANGED(Topic.PLAYERS),
        KICKED(Topic.PLAYERS),
        BANNED(Topic.PLAYERS),
        BAN_ENDED(Topic.PLAYERS),

        BACKED_UP(Topic.BACKUPS),
        BACKUP_FAILED(Topic.BACKUPS),
        WENT_BACK(Topic.BACKUPS),
        BACKUP_NAMED(Topic.BACKUPS),
        BACKUP_DELETED(Topic.BACKUPS),
        BACKUPS_CLEANED_UP(Topic.BACKUPS),
        BACKUPS_DAMAGED(Topic.BACKUPS),
        BACKUP_HOURS_CHANGED(Topic.BACKUPS),
        BACKUP_KEEPING_CHANGED(Topic.BACKUPS);

        private final Topic topic;

        What(Topic topic) {
            this.topic = topic;
        }

        public Topic topic() {
            return topic;
        }
    }
}
