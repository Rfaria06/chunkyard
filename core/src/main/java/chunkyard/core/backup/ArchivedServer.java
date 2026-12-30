package chunkyard.core.backup;

import java.time.Instant;
import java.util.Optional;

import chunkyard.core.server.Server;

/**
 * A server that nobody plays on for now.
 *
 * @param at     when it was archived. For one that Chunkyard only knows from the backups, when the last one was made
 * @param by     the name of the person who archived it
 * @param backup the moment it comes back to. Empty if nobody can read a backup of it
 * @param found  whether Chunkyard only knows it from the backups, because its database is gone or another one
 */
public record ArchivedServer(Server server, Instant at, Optional<String> by, Optional<Backup> backup, boolean found) {
}
