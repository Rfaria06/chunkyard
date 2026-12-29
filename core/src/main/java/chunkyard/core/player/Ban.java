package chunkyard.core.player;

import java.time.Instant;
import java.util.Optional;

/**
 * Why somebody cannot join.
 *
 * @param reason what they read when they try, or empty if nobody gave one
 * @param until  empty if it does not end on its own
 */
public record Ban(String reason, Instant since, Optional<Instant> until) {
}
