package chunkyard.core.player;

/** Somebody who has Minecraft, whether or not they ever played here. */
public record Profile(PlayerId id, String name) {
}
