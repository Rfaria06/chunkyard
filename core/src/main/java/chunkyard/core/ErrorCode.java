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

    /** There is nothing here that could run a server, or it does not answer. */
    SERVERS_CANNOT_RUN,
    MINECRAFT_UNREACHABLE,
    DOWNLOAD_FAILED,
    PORT_TAKEN,
    SERVER_CRASHED,
    SERVER_OUT_OF_MEMORY,
    UNEXPECTED
}
