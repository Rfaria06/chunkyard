package chunkyard.core;

/** Every way the core refuses a request. The sentence people read for each code belongs to the adapters. */
public enum ErrorCode {
    ADMIN_ONLY,
    /** Nobody like that has ever signed in. */
    PERSON_NOT_FOUND,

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
    /** Nobody has this name in Minecraft. */
    PLAYER_UNKNOWN,
    /** Neither on a list of the server nor ever seen there. */
    PLAYER_NOT_FOUND,
    /** One of the files with people cannot be read. Writing it anew would lose everybody who is in it. */
    PLAYERS_UNREADABLE,
    BAN_INVALID,
    /** An older server only learns when it starts who is a moderator. */
    ROLE_NEEDS_STOP,
    SETTING_NOT_FOUND,
    SETTING_INVALID,
    WORLD_NOT_FOUND,
    WORLD_NAME_INVALID,
    WORLD_IN_USE,
    /** There is no world in what was uploaded. */
    WORLD_MISSING,
    /** A newer Minecraft has played it, and no version can open a world from its future. */
    WORLD_TOO_NEW,
    UPLOAD_BROKEN,
    /** There is neither a server nor a world in what was uploaded. */
    IMPORT_EMPTY,
    /** What was uploaded a while ago is gone, because nobody has made a server from it. */
    IMPORT_NOT_FOUND,
    /** This kind of server takes neither mods nor plugins. */
    MODS_IMPOSSIBLE,
    MOD_NOT_FOUND,
    /** It exists, but not for the kind and version of this server. */
    MOD_NOT_READY,
    /** It only does something in the game of a player. */
    MOD_ONLY_FOR_PLAYERS,
    /** It does not work together with another one that is there. */
    MOD_CONFLICT,
    /** Others do not work without it. */
    MOD_NEEDED,
    /** It belongs to the modpack of the server, so it can be turned off but not removed. */
    MOD_PACKED,
    /** What was uploaded is no mod or plugin for this kind of server. */
    MOD_FILE_WRONG,
    /** Its author wants that people download it themselves, and nobody has done that yet. */
    MOD_BY_HAND,
    /** What was uploaded is none of the files that somebody had to download. */
    MOD_FILE_OTHER,
    /** The server has the same mod from another place. */
    MOD_THERE_ALREADY,
    /** This place for mods and modpacks needs a key, and nobody has given one. */
    SOURCE_NOT_CONNECTED,
    /** This place for mods and modpacks does not accept the key. */
    SOURCE_KEY_WRONG,
    /** There is no such modpack, or no version of it that a server could have. */
    MODPACK_NOT_FOUND,
    /** Some of its files have to be downloaded by a person, and are not there yet. */
    MODPACK_FILES_MISSING,
    /** What was uploaded is none of the files that the modpack still needs. */
    MODPACK_FILE_WRONG,
    /** The modpack is made for something that Chunkyard cannot run. */
    MODPACK_IMPOSSIBLE,
    /** Something on the server has no version for that Minecraft yet. */
    UPGRADE_NOT_READY,
    /** The last changes may still be taken back, as nobody could join since then. */
    UPGRADE_UNFINISHED,
    /** There is no upgrade that could be undone. */
    UPGRADE_NOT_FOUND,
    FILE_NOT_FOUND,
    FILE_PATH_INVALID,
    /** It is no text, too long, or not for people to change. */
    FILE_NOT_EDITABLE,
    /** Somebody else has changed it since it was opened. */
    FILE_CHANGED,
    /** Another job already works on the same server, or on the backups of all servers. */
    JOB_RUNNING,

    /** There is nothing here that could run a server, or it does not answer. */
    SERVERS_CANNOT_RUN,
    /** What runs the servers is there, but did not do what it was asked. */
    RUNTIME_REFUSED,
    MINECRAFT_UNREACHABLE,
    /** Nobody on the internet could look whether friends can reach a server. */
    OUTSIDE_UNREACHABLE,
    /** The makers of what takes plugins or mods do not answer. */
    SOFTWARE_UNREACHABLE,
    /** The place where mods and plugins come from does not answer. */
    MODS_UNREACHABLE,
    DOWNLOAD_FAILED,
    /** The installer of what loads the mods did not get through. */
    SOFTWARE_NOT_INSTALLED,
    PORT_TAKEN,
    SERVER_CRASHED,
    SERVER_OUT_OF_MEMORY,
    /** Mods miss something or do not get along, so the server did not even start. */
    MODS_KEEP_IT_DOWN,
    /** It is online, but did not do what it was told. */
    SERVER_NOT_ANSWERING,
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
