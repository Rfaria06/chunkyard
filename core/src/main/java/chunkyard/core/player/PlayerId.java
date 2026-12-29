package chunkyard.core.player;

import java.util.UUID;

/** Stays the same when somebody changes their name in Minecraft. */
public record PlayerId(UUID value) {

    @Override
    public String toString() {
        return value.toString();
    }
}
