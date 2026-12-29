package chunkyard.core.server;

import java.time.Duration;
import java.time.Instant;

/** A server together with what it is doing right now. */
public record ServerNow(Server server, ServerStatus status) {

    /** How long somebody has played on it until this moment, all in all. */
    public Duration playedUntil(Instant now) {
        return server.playedAt(now, !status.players().isEmpty()).played();
    }
}
