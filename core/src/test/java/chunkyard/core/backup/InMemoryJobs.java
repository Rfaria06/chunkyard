package chunkyard.core.backup;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import chunkyard.core.job.Job;
import chunkyard.core.job.JobEnd;
import chunkyard.core.job.JobId;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.port.Jobs;
import chunkyard.core.server.ServerId;

public final class InMemoryJobs implements Jobs {

    private final List<Job> jobs = new ArrayList<>();

    @Override
    public synchronized void add(Job job) {
        jobs.add(job);
    }

    @Override
    public synchronized void end(JobId id, JobEnd end) {
        jobs.replaceAll(job -> job.id().equals(id)
                ? new Job(id, job.kind(), job.server(), job.target(), job.startedBy(), job.startedAt(), Optional.of(end))
                : job);
    }

    @Override
    public synchronized List<Job> unfinished() {
        return jobs.stream().filter(job -> job.end().isEmpty()).toList();
    }

    @Override
    public synchronized List<Job> ended(int most) {
        return jobs.reversed().stream().filter(job -> job.end().isPresent()).limit(most).toList();
    }

    @Override
    public synchronized Optional<Job> lastEnded(JobKind kind, Optional<ServerId> server) {
        return jobs.stream()
                .filter(job -> job.kind() == kind && job.server().equals(server) && job.end().isPresent())
                .max(Comparator.comparing(Job::startedAt));
    }

    @Override
    public synchronized void forgetBefore(Instant time) {
        jobs.removeIf(job -> job.end().isPresent() && job.startedAt().isBefore(time));
    }
}
