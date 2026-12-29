package chunkyard.core.backup;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.job.JobId;
import chunkyard.core.job.JobNow;
import chunkyard.core.job.JobRunner;
import chunkyard.core.job.JobWatcher;
import chunkyard.core.job.port.Jobs;

/** Only admins see tasks so far, because nobody can be given access to a server yet. */
@UseCase
public final class ManageTasks {

    private static final int MOST_ENDED = 50;

    private final Timetable timetable;
    private final JobRunner runner;
    private final Jobs jobs;

    public ManageTasks(Timetable timetable, JobRunner runner, Jobs jobs) {
        this.timetable = timetable;
        this.runner = runner;
        this.jobs = jobs;
    }

    public List<ScheduledTask> list(Actor actor) {
        return actor.admin() ? timetable.tasks() : List.of();
    }

    /** Runs a task now, also if nothing has changed since the last time. */
    public JobNow run(Actor actor, String task) {
        actor.requireAdmin();
        ScheduledTask found = timetable.tasks().stream()
                .filter(known -> known.id().equals(task))
                .findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.TASK_NOT_FOUND));
        return runner.start(found.kind(), found.server(), Optional.empty(), Optional.of(actor.name()));
    }

    /** What needs somebody, most urgent first. */
    public List<Attention> attention(Actor actor) {
        return actor.admin() ? timetable.attention() : List.of();
    }

    /** Everything that is running, and then what has ended, newest first. */
    public List<JobNow> jobs(Actor actor) {
        return actor.admin()
                ? Stream.concat(runner.running().stream(),
                        jobs.ended(MOST_ENDED).stream().map(job -> new JobNow(job, 100))).toList()
                : List.of();
    }

    /** Leaves everything as if the job had never started. */
    public void stop(Actor actor, JobId job) {
        actor.requireAdmin();
        runner.stop(job);
    }

    /**
     * Tells the watcher about every running job now and about every change from then on.
     *
     * @return ends the watching
     */
    public Runnable watch(Actor actor, JobWatcher watcher) {
        return actor.admin() ? runner.watch(watcher) : () -> {
        };
    }
}
