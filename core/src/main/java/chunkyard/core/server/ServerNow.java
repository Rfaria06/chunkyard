package chunkyard.core.server;

/** A server together with what it is doing right now. */
public record ServerNow(Server server, ServerStatus status) {
}
