package chunkyard.core.server;

/**
 * All that a friend without a login gets to know about a server.
 *
 * @param open whether everyone who has the address can join, and not only those somebody added
 */
public record JoinPage(String server, Picture picture, String version, String owner, int port, boolean online, int playing,
        boolean open) {
}
