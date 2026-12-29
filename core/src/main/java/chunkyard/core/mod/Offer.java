package chunkyard.core.mod;

/**
 * A mod or plugin in the catalog that fits a server.
 *
 * @param text one sentence about what it does
 * @param page where people can read more about it
 */
public record Offer(String project, String name, String text, Friends friends, long downloads, String page) {
}
