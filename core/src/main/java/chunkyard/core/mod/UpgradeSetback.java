package chunkyard.core.mod;

/**
 * The server could not move to another version of Minecraft, or of its modpack.
 *
 * @param version the one it should have got
 */
public record UpgradeSetback(String version, Setback setback) {
}
