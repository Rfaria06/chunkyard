package chunkyard.core.server;

import java.util.UUID;

public record ServerId(UUID value) {

    @Override
    public String toString() {
        return value.toString();
    }
}
