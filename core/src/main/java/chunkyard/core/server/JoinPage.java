package chunkyard.core.server;

/** All that a friend without a login gets to know about a server. */
public record JoinPage(String server, World world, String version, String owner, int port, boolean online, int playing) {
}
