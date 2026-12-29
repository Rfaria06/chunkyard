package chunkyard.core.world;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Follows from the folder of a world, so that a world somebody put there by hand has one as well. */
public record WorldId(UUID value) {

    public static WorldId of(String folder) {
        return new WorldId(UUID.nameUUIDFromBytes(folder.getBytes(StandardCharsets.UTF_8)));
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
