package chunkyard.core.job;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import chunkyard.core.server.ServerId;

/**
 * Long work, while it runs and afterwards.
 *
 * @param server    empty if it is for all servers
 * @param target    what it needs to know besides the server, such as the backup to go back to
 * @param startedBy the name of a person, or empty if Chunkyard did it on its own
 * @param end       empty while it runs
 */
public record Job(JobId id, JobKind kind, Optional<ServerId> server, Optional<UUID> target, Optional<String> startedBy,
        Instant startedAt, Optional<JobEnd> end) {

    Job ended(JobEnd how) {
        return new Job(id, kind, server, target, startedBy, startedAt, Optional.of(how));
    }
}
