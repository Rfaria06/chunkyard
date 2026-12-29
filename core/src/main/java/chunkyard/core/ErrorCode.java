package chunkyard.core;

/** Every way the core refuses a request. The sentence people read for each code belongs to the adapters. */
public enum ErrorCode {
    ADMIN_ONLY,

    SERVER_NOT_FOUND,
    SERVER_NAME_INVALID,
    SERVER_BUSY,
    SERVER_NOT_ONLINE,
    LICENCE_NOT_ACCEPTED,
    VERSION_UNKNOWN,
    MEMORY_INVALID,
    COMMAND_INVALID,
    JOIN_LINK_UNKNOWN,
    BACKUP_NOT_FOUND,
    BACKUP_NAME_INVALID,
    BACKUP_DAMAGED,
    INTERVAL_INVALID,
    TASK_NOT_FOUND,
    /** Another job already works on the same server, or on the backups of all servers. */
    JOB_RUNNING,

    /** There is nothing here that could run a server, or it does not answer. */
    SERVERS_CANNOT_RUN,
    MINECRAFT_UNREACHABLE,
    DOWNLOAD_FAILED,
    PORT_TAKEN,
    SERVER_CRASHED,
    SERVER_OUT_OF_MEMORY,
    /** It does not confirm that it has saved its world, so its files are not safe to copy. */
    SERVER_NOT_SAVING,
    /** The place for backups cannot be reached, or does not let Chunkyard write. */
    BACKUPS_UNREACHABLE,
    BACKUPS_DAMAGED,
    DISK_FULL,
    /** Only some of a server's files were replaced, so it has to go back to a backup once more. */
    STOPPED_HALFWAY,
    UNEXPECTED
}
