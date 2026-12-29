package chunkyard.core.job.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import chunkyard.core.job.Job;
import chunkyard.core.job.JobEnd;
import chunkyard.core.job.JobId;
import chunkyard.core.job.JobKind;
import chunkyard.core.server.ServerId;

public interface Jobs {

    void add(Job job);

    void end(JobId id, JobEnd end);

    /** Oldest first. */
    List<Job> unfinished();

    /** Those that ended, newest first. */
    List<Job> ended(int most);

    Optional<Job> lastEnded(JobKind kind, Optional<ServerId> server);

    void forgetBefore(Instant time);
}
