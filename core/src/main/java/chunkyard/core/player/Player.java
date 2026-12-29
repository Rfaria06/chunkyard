package chunkyard.core.player;

import java.time.Instant;
import java.util.Optional;

/**
 * Somebody who has to do with a server.
 *
 * @param allowed  whether they are on the list of people who can join
 * @param lastSeen when they joined or left for the last time, as far as Chunkyard has seen it
 */
public record Player(Profile profile, Role role, boolean allowed, boolean playing, Optional<Instant> lastSeen,
        Optional<Ban> ban) {
}
