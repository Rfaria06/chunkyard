package chunkyard.core.mod;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Follows from the name of the file, so that a mod somebody put there by hand has one as well. */
public record ModId(UUID value) {

    public static ModId of(String file) {
        return new ModId(UUID.nameUUIDFromBytes(file.getBytes(StandardCharsets.UTF_8)));
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
