package chunkyard.core.mod;

/**
 * A modpack that a new server gets with its first start.
 *
 * @param release which version of it
 */
record ModpackWish(Source source, String project, String release) {
}
