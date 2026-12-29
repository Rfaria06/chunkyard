package chunkyard.core.backup;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.backup.Attention.Kind;
import chunkyard.core.backup.ScheduledTask.Rhythm;
import chunkyard.core.installation.port.Settings;
import chunkyard.core.job.Job;
import chunkyard.core.job.JobEnd;
import chunkyard.core.job.JobEnd.Outcome;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobNow;
import chunkyard.core.job.JobRunner;
import chunkyard.core.job.port.Jobs;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerNow;

/**
 * Knows what has to run when, and starts it. It checks no permissions, so it is only for the use cases.
 *
 * <p>What was missed while Chunkyard was off is done as soon as it is back, because the computer of a host at home
 * is rarely on at night.
 */
public final class Timetable {

    private static final Logger LOG = System.getLogger(Timetable.class.getName());

    static final List<Integer> POSSIBLE_HOURS = List.of(1, 2, 6);
    private static final String HOURS = "backup.hours";
    private static final int USUAL_HOURS = 2;

    private static final LocalTime CLEAN_UP = LocalTime.of(4, 0);
    private static final LocalTime CHECK = LocalTime.of(5, 0);
    private static final Duration AFTER_FAILURE = Duration.ofMinutes(30);
    private static final Duration OVERDUE = Duration.ofHours(1);
    private static final Duration REMEMBERED = Duration.ofDays(90);
    private static final Set<JobKind> LOOKING = Set.of(JobKind.LOOK_FOR_UPDATES, JobKind.LOOK_FOR_VERSIONS);

    private final ServerFleet fleet;
    private final BackupVault vault;
    private final JobRunner runner;
    private final Jobs jobs;
    private final Settings settings;
    private final List<OtherTasks> others;
    private final InstantSource clock;
    private final ZoneId zone;

    /** @param zone where it has to be night for what runs at night */
    public Timetable(ServerFleet fleet, BackupVault vault, JobRunner runner, Jobs jobs, Settings settings,
            List<OtherTasks> others, InstantSource clock, ZoneId zone) {
        this.fleet = fleet;
        this.vault = vault;
        this.runner = runner;
        this.jobs = jobs;
        this.settings = settings;
        this.others = others;
        this.clock = clock;
        this.zone = zone;
    }

    /** Starts whatever is due, again and again, until the thread is interrupted. */
    public void run(Duration pause) throws InterruptedException {
        while (true) {
            try {
                startDue();
            } catch (RuntimeException e) {
                LOG.log(Level.ERROR, "Could not find out which tasks are due", e);
            }
            Thread.sleep(pause);
        }
    }

    void startDue() {
        Instant now = clock.instant();
        for (ScheduledTask task : tasks()) {
            if (task.running().isEmpty() && task.next().isPresent() && !task.next().get().isAfter(now)) {
                try {
                    runner.start(task.kind(), task.server(), Optional.empty(), Optional.empty());
                    if (task.kind() == JobKind.CLEAN_UP) {
                        jobs.forgetBefore(now.minus(REMEMBERED));
                    }
                } catch (ChunkyardException e) {
                    if (e.code() != ErrorCode.JOB_RUNNING) {
                        throw e;
                    }
                    // Another job is in the way, and this one gets its turn afterwards.
                }
            }
        }
    }

    List<ScheduledTask> tasks() {
        List<ServerNow> servers = fleet.all();
        if (servers.isEmpty()) {
            return List.of();
        }
        List<JobNow> running = runner.running();
        List<ScheduledTask> tasks = new ArrayList<>();
        servers.forEach(server -> tasks.add(backUp(server, running)));
        others.forEach(other -> tasks.addAll(other.tasks(running)));
        tasks.add(nightly("clean-up", JobKind.CLEAN_UP, Rhythm.DAILY, running));
        tasks.add(nightly("check", JobKind.CHECK, Rhythm.WEEKLY, running));
        return tasks;
    }

    private ScheduledTask backUp(ServerNow now, List<JobNow> running) {
        Server server = now.server();
        Optional<Job> last = jobs.lastEnded(JobKind.BACK_UP, Optional.of(server.id()));
        boolean playing = !now.status().players().isEmpty();
        return new ScheduledTask("back-up-" + server.id(), JobKind.BACK_UP, Optional.of(server.id()),
                Rhythm.WHILE_PLAYED, hours(), nextBackup(server, playing, last),
                runningOne(running, JobKind.BACK_UP, Optional.of(server.id())), last);
    }

    /** Empty if nobody has played since the last backup, because then nothing has changed. */
    private Optional<Instant> nextBackup(Server server, boolean playing, Optional<Job> last) {
        Optional<Instant> newest = newestBackup(server.id(), last);
        boolean played = playing || server.lastPlayed().isPresent()
                && (newest.isEmpty() || server.lastPlayed().get().isAfter(newest.get()));
        if (!played) {
            return Optional.empty();
        }
        Instant next = newest.map(at -> at.plus(Duration.ofHours(hours())))
                .or(server::lastPlayed)
                .orElseGet(clock::instant);
        // One that somebody stopped is not started again right away, and neither is one that failed.
        Optional<Instant> notBefore = last.filter(job -> newest.isEmpty() || job.startedAt().isAfter(newest.get()))
                .flatMap(job -> job.end().map(JobEnd::outcome).map(outcome -> job.startedAt().plus(
                        outcome == Outcome.FAILED ? AFTER_FAILURE : Duration.ofHours(hours()))));
        return notBefore.filter(time -> time.isAfter(next)).or(() -> Optional.of(next));
    }

    private Optional<Instant> newestBackup(ServerId server, Optional<Job> last) {
        try {
            return vault.of(server).stream().map(Backup::at).findFirst();
        } catch (ChunkyardException e) {
            // The storage does not answer. The next try will say so.
            return last.filter(job -> outcome(job) == Outcome.DONE).map(Job::startedAt);
        }
    }

    private ScheduledTask nightly(String id, JobKind kind, Rhythm rhythm, List<JobNow> running) {
        Optional<Job> last = jobs.lastEnded(kind, Optional.empty());
        Instant since = last.map(Job::startedAt).or(this::oldestBackup).orElseGet(clock::instant);
        return new ScheduledTask(id, kind, Optional.empty(), rhythm, 0, Optional.of(nextNight(since, rhythm)),
                runningOne(running, kind, Optional.empty()), last);
    }

    private Optional<Instant> oldestBackup() {
        try {
            return vault.oldest();
        } catch (ChunkyardException e) {
            return Optional.empty();
        }
    }

    private Instant nextNight(Instant after, Rhythm rhythm) {
        ZonedDateTime from = after.atZone(zone);
        ZonedDateTime next = rhythm == Rhythm.DAILY
                ? from.with(CLEAN_UP)
                : from.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).with(CHECK);
        if (!next.isAfter(from)) {
            next = rhythm == Rhythm.DAILY ? next.plusDays(1) : next.plusWeeks(1);
        }
        return next.toInstant();
    }

    private static Optional<JobNow> runningOne(List<JobNow> running, JobKind kind, Optional<ServerId> server) {
        return running.stream()
                .filter(now -> now.job().kind() == kind && Objects.equals(now.job().server(), server))
                .findFirst();
    }

    List<Attention> attention() {
        List<ScheduledTask> tasks = tasks();
        List<Attention> attention = new ArrayList<>();
        others.forEach(other -> attention.addAll(other.attention()));
        for (ScheduledTask task : tasks) {
            Optional<Job> failed = task.last().filter(job -> outcome(job) == Outcome.FAILED);
            if (failed.isPresent()) {
                // Whoever has something new often does not answer for a while, and nothing is lost by that.
                if (!LOOKING.contains(task.kind())) {
                    attention.add(Attention.to(Kind.TASK_FAILED, task, failed.get().end().flatMap(JobEnd::problem)));
                }
            } else if (task.running().isEmpty() && task.kind() == JobKind.BACK_UP
                    && task.next().filter(next -> next.plus(OVERDUE).isBefore(clock.instant())).isPresent()) {
                attention.add(Attention.to(Kind.BACKUP_OVERDUE, task, Optional.empty()));
            }
        }
        if (!tasks.isEmpty() && vault.place().besideWorlds()) {
            attention.add(new Attention(Kind.BACKUPS_BESIDE_WORLDS, Optional.empty(), Optional.empty(), Optional.empty(),
                    0, Optional.empty()));
        }
        return attention;
    }

    private static Outcome outcome(Job job) {
        return job.end().orElseThrow().outcome();
    }

    int hours() {
        return settings.get(HOURS).map(Integer::valueOf).orElse(USUAL_HOURS);
    }

    void setHours(int hours) {
        if (!POSSIBLE_HOURS.contains(hours)) {
            throw new ChunkyardException(ErrorCode.INTERVAL_INVALID);
        }
        settings.set(HOURS, String.valueOf(hours));
    }
}
