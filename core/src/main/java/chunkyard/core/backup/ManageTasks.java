package chunkyard.core.backup;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.AccessBook;
import chunkyard.core.account.Actor;
import chunkyard.core.job.Job;
import chunkyard.core.job.JobId;
import chunkyard.core.job.JobNow;
import chunkyard.core.job.JobRunner;
import chunkyard.core.job.JobWatcher;
import chunkyard.core.job.port.Jobs;
import chunkyard.core.server.ServerId;

/** Helpers only see what is about the servers that they help on, and cannot start or stop any of it. */
@UseCase
public final class ManageTasks {

    private static final int MOST_ENDED = 50;

    private final Timetable timetable;
    private final JobRunner runner;
    private final Jobs jobs;
    private final AccessBook access;

    public ManageTasks(Timetable timetable, JobRunner runner, Jobs jobs, AccessBook access) {
        this.timetable = timetable;
        this.runner = runner;
        this.jobs = jobs;
        this.access = access;
    }

    public List<ScheduledTask> list(Actor actor) {
        return timetable.tasks().stream().filter(task -> isVisible(actor, task.server())).toList();
    }

    private static boolean isVisible(Actor actor, Optional<ServerId> server) {
        return actor.admin() || server.filter(actor.helps()::contains).isPresent();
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

    /** What needs somebody, most urgent first. Helpers only hear about what they can do something about. */
    public List<Attention> attention(Actor actor) {
        return timetable.attention().stream()
                .filter(attention -> actor.admin()
                        || attention.kind().isForHelpers() && isVisible(actor, attention.server()))
                .toList();
    }

    /** Everything that is running, and then what has ended, newest first. */
    public List<JobNow> jobs(Actor actor) {
        return Stream.concat(runner.running().stream(),
                        jobs.ended(MOST_ENDED).stream().map(job -> new JobNow(job, 100)))
                .filter(now -> isVisible(actor, now.job().server()))
                .toList();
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
        return runner.watch(now -> {
            Job job = now.job();
            if (actor.admin() || job.server().filter(access.of(actor.id())::contains).isPresent()) {
                watcher.changed(now);
            }
        });
    }
}
