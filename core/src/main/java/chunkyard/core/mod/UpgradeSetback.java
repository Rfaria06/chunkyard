package chunkyard.core.mod;

/**
 * The server could not move to another version of Minecraft.
 *
 * @param version the one it should have got
 */
public record UpgradeSetback(String version, Setback setback) {
}
