package chunkyard.core.player;

import java.util.List;

/**
 * Everybody who has to do with a server, by name.
 *
 * @param open whether everyone who has the address can join, and not only those who are allowed
 */
public record PlayerList(boolean open, List<Player> players) {
}
