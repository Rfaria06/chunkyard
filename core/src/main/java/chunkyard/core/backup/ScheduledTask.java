package chunkyard.core.backup;

import java.time.Instant;
import java.util.Optional;

import chunkyard.core.job.Job;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobNow;
import chunkyard.core.server.ServerId;

/**
 * Something Chunkyard does again and again without being asked.
 *
 * @param server  empty if it is for all servers
 * @param hours   how much time is between two runs, only for {@link Rhythm#WHILE_PLAYED} and {@link Rhythm#ALL_DAY}
 * @param next    empty if it waits until somebody plays again. In the past if it is about to start
 * @param running the run that is going on right now
 * @param last    the last run that ended, if there was one
 */
public record ScheduledTask(String id, JobKind kind, Optional<ServerId> server, Rhythm rhythm, int hours,
        Optional<Instant> next, Optional<JobNow> running, Optional<Job> last) {

    public enum Rhythm {
        WHILE_PLAYED, ALL_DAY, DAILY, WEEKLY
    }
}
