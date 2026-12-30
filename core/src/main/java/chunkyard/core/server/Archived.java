package chunkyard.core.server;

import java.time.Instant;
import java.util.Optional;

/**
 * A server that nobody plays on for now. Only its backups are left.
 *
 * @param by the name of the person who archived it
 */
public record Archived(Server server, Instant at, Optional<String> by) {
}
