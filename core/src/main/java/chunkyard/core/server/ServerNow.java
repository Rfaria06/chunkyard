package chunkyard.core.server;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * A server together with what it is doing right now.
 *
 * @param health only while it is online, and not in its first moments
 */
public record ServerNow(Server server, ServerStatus status, Optional<Health> health) {

    /** How long somebody has played on it until this moment, all in all. */
    public Duration playedUntil(Instant now) {
        return server.playedAt(now, !status.players().isEmpty()).played();
    }
}
