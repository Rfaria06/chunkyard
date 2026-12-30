package chunkyard.core.player;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import chunkyard.core.server.ServerId;

/**
 * Somebody who can join at least one server.
 *
 * @param servers  the ones they can join
 * @param playing  the one they are playing on right now
 * @param lastSeen when they joined or left any of them for the last time
 */
public record Friend(Profile profile, List<ServerId> servers, Optional<ServerId> playing, Optional<Instant> lastSeen) {
}
