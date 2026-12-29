package chunkyard.core.world;

import java.time.Instant;
import java.util.Optional;

import chunkyard.core.server.Picture;

/**
 * One of the worlds of a server, which plays one of them at a time.
 *
 * @param name       empty for the first world, which nobody has named
 * @param size       in bytes
 * @param lastPlayed when it was open for the last time. Empty for a new world that no server has opened yet
 */
public record World(WorldId id, Optional<String> name, Picture picture, boolean inUse, long size,
        Optional<Instant> lastPlayed) {
}
