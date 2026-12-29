package chunkyard.core.server;

import java.util.List;

/**
 * All that a friend without a login gets to know about a server.
 *
 * @param versions which versions of the game can join, newest first
 * @param paused whether time stands still there until somebody joins
 * @param open whether everyone who has the address can join, and not only those somebody added
 */
public record JoinPage(String server, Picture picture, String version, List<String> versions, String owner, int port,
        boolean online, boolean paused, int playing, boolean open) {
}
