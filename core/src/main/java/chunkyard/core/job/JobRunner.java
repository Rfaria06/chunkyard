package chunkyard.core.job;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.InstantSource;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.job.JobEnd.Outcome;
import chunkyard.core.job.port.Jobs;
import chunkyard.core.server.ServerId;

/**
 * Runs long work, one job at a time for each server. It checks no permissions, so it is only for the use cases.
 *
 * <p>A job that Chunkyard could not finish before it went down is done again from the start by {@link #resume}, so
 * every worker has to cope with what an earlier attempt left behind.
 */
public final class JobRunner {

    private static final Logger LOG = System.getLogger(JobRunner.class.getName());

    private final Jobs jobs;
    private final Executor threads;
    private final InstantSource clock;
    private final Map<JobKind, Worker> workers = new EnumMap<>(JobKind.class);
    private final Map<JobId, Running> running = new LinkedHashMap<>();
    private final Set<JobWatcher> watchers = new CopyOnWriteArraySet<>();

    /** @param threads has to run every task on a thread of its own */
    public JobRunner(Jobs jobs, Executor threads, InstantSource clock) {
        this.jobs = jobs;
        this.threads = threads;
        this.clock = clock;
    }

    /** Has to be called for every kind before the first job starts. */
    public void teach(JobKind kind, Worker worker) {
        workers.put(kind, worker);
    }

    /** The servers with a job of this kind that Chunkyard could not finish before it went down. */
    public Set<ServerId> unfinished(JobKind kind) {
        return jobs.unfinished().stream()
                .filter(job -> job.kind() == kind)
                .flatMap(job -> job.server().stream())
                .collect(Collectors.toSet());
    }

    /** Has to be called once when Chunkyard starts, after the servers know that they are waited for. */
    public void resume() {
        for (Job job : jobs.unfinished()) {
            run(job);
        }
    }

    /** @throws ChunkyardException with {@code JOB_RUNNING} while another job works on the same */
    public JobNow start(JobKind kind, Optional<ServerId> server, Optional<UUID> target, Optional<String> startedBy) {
        Job job = new Job(new JobId(UUID.randomUUID()), kind, server, target, startedBy, clock.instant(), Optional.empty());
        synchronized (this) {
            if (running.values().stream().anyMatch(other -> other.isInTheWayOf(job))) {
                throw new ChunkyardException(ErrorCode.JOB_RUNNING);
            }
            jobs.add(job);
            return run(job);
        }
    }

    /** The job ends as soon as it notices. One that is over already stays as it is. */
    public synchronized void stop(JobId id) {
        Running job = running.get(id);
        if (job != null) {
            job.stopped = true;
        }
    }

    public synchronized List<JobNow> running() {
        return running.values().stream().map(Running::now).toList();
    }

    /** The watcher hears about every running job at once, and then about every change until it is run off the list. */
    public Runnable watch(JobWatcher watcher) {
        watchers.add(watcher);
        running().forEach(watcher::changed);
        return () -> watchers.remove(watcher);
    }

    private synchronized JobNow run(Job job) {
        Running started = new Running(job);
        running.put(job.id(), started);
        tell(started.now());
        threads.execute(() -> {
            JobEnd end = work(started);
            if (end != null) {
                end(started, end);
            }
        });
        return started.now();
    }

    /** Returns nothing if Chunkyard is going down. The job then stays unfinished and is done again after the next start. */
    private JobEnd work(Running running) {
        Job job = running.job;
        try {
            JobResult result = workers.get(job.kind()).work(job, running);
            return result.damaged() == 0
                    ? new JobEnd(clock.instant(), Outcome.DONE, Optional.empty(), result)
                    : new JobEnd(clock.instant(), Outcome.FAILED, Optional.of(ErrorCode.BACKUPS_DAMAGED), result);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (JobStopped e) {
            return new JobEnd(clock.instant(), Outcome.STOPPED, Optional.empty(), JobResult.NOTHING);
        } catch (RuntimeException e) {
            if (Thread.currentThread().isInterrupted()) {
                return null;
            }
            LOG.log(Level.ERROR, "The job " + job.kind() + " failed", e);
            ErrorCode problem = e instanceof ChunkyardException known ? known.code() : ErrorCode.UNEXPECTED;
            return new JobEnd(clock.instant(), Outcome.FAILED, Optional.of(problem), JobResult.NOTHING);
        }
    }

    private void end(Running started, JobEnd end) {
        try {
            jobs.end(started.job.id(), end);
        } finally {
            synchronized (this) {
                running.remove(started.job.id());
            }
            tell(new JobNow(started.job.ended(end), 100));
        }
    }

    private void tell(JobNow now) {
        watchers.forEach(watcher -> watcher.changed(now));
    }

    @FunctionalInterface
    public interface Worker {

        JobResult work(Job job, Progress progress) throws InterruptedException;
    }

    /** What a worker says about how far it is. */
    @FunctionalInterface
    public interface Progress {

        /** Has to be called often, because it ends the work with an exception once somebody has stopped the job. */
        void reached(int percent);
    }

    private final class Running implements Progress {

        private final Job job;
        private volatile int percent;
        private volatile boolean stopped;

        Running(Job job) {
            this.job = job;
        }

        JobNow now() {
            return new JobNow(job, percent);
        }

        /** Two servers have nothing to do with each other, but a clean-up and a check would only slow each other down. */
        boolean isInTheWayOf(Job other) {
            return job.server().equals(other.server());
        }

        @Override
        public void reached(int percent) {
            if (stopped) {
                throw new JobStopped();
            }
            if (percent != this.percent) {
                this.percent = percent;
                tell(now());
            }
        }
    }
}
