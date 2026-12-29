package chunkyard.core.mod;

import java.util.Optional;

/**
 * A mod or plugin in the catalog that fits a server.
 *
 * @param text    one sentence about what it does
 * @param friends empty if the catalog does not say that before somebody adds it
 * @param page    where people can read more about it
 */
public record Offer(String project, String name, String text, Optional<Friends> friends, long downloads, String page) {
}
