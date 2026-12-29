package chunkyard.core.upgrade;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.backup.Attention;
import chunkyard.core.backup.Attention.Kind;
import chunkyard.core.backup.OtherTasks;
import chunkyard.core.backup.ScheduledTask;
import chunkyard.core.backup.ScheduledTask.Rhythm;
import chunkyard.core.job.Job;
import chunkyard.core.job.JobEnd.Outcome;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobNow;
import chunkyard.core.job.JobResult;
import chunkyard.core.job.JobRunner;
import chunkyard.core.job.JobRunner.Progress;
import chunkyard.core.job.port.Jobs;
import chunkyard.core.mod.ModShelf;
import chunkyard.core.mod.UpgradeSetback;
import chunkyard.core.server.FriendVersions;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerNow;

/**
 * Looks for new versions of Minecraft again and again, and for whether every server is ready for them by now. It checks no
 * permissions, so it is only for the use cases.
 */
public final class UpgradeWatch implements OtherTasks {

    private static final Logger LOG = System.getLogger(UpgradeWatch.class.getName());

    private static final int HOURS = 6;
    private static final Duration AFTER_FAILURE = Duration.ofMinutes(30);

    private final ServerFleet fleet;
    private final Jobs jobs;
    private final UpgradeScout scout;
    private final ModShelf shelf;
    private final FriendVersions friends;

    public UpgradeWatch(ServerFleet fleet, Jobs jobs, UpgradeScout scout, ModShelf shelf, FriendVersions friends) {
        this.fleet = fleet;
        this.jobs = jobs;
        this.scout = scout;
        this.shelf = shelf;
        this.friends = friends;
    }

    public void teach(JobRunner runner) {
        runner.teach(JobKind.LOOK_FOR_VERSIONS, this::look);
    }

    private JobResult look(Job job, Progress progress) {
        List<Server> servers = servers().toList();
        Optional<ChunkyardException> problem = Optional.empty();
        int found = 0;
        for (int i = 0; i < servers.size(); i++) {
            progress.reached(i * 100 / servers.size());
            Server server = servers.get(i);
            friends.look(server.version());
            try {
                found += scout.look(server).isPresent() ? 1 : 0;
            } catch (ChunkyardException e) {
                LOG.log(Level.WARNING, "Could not find out which version " + server.name() + " could get next", e);
                problem = problem.or(() -> Optional.of(e));
            }
        }
        if (problem.isPresent()) {
            throw problem.get();
        }
        return JobResult.found(found);
    }

    @Override
    public List<ScheduledTask> tasks(List<JobNow> running) {
        Optional<Job> last = jobs.lastEnded(JobKind.LOOK_FOR_VERSIONS, Optional.empty());
        Instant next = last.map(job -> job.startedAt().plus(
                job.end().orElseThrow().outcome() == Outcome.FAILED ? AFTER_FAILURE : Duration.ofHours(HOURS)))
                // It is due already.
                .orElse(Instant.EPOCH);
        return List.of(new ScheduledTask("look-for-versions", JobKind.LOOK_FOR_VERSIONS, Optional.empty(), Rhythm.ALL_DAY,
                HOURS, Optional.of(next),
                running.stream().filter(now -> now.job().kind() == JobKind.LOOK_FOR_VERSIONS).findFirst(), last));
    }

    @Override
    public List<Attention> attention() {
        return servers().flatMap(server -> attention(server).stream()).toList();
    }

    private Optional<Attention> attention(Server server) {
        Optional<UpgradeSetback> setback = shelf.upgradeSetback(server.id());
        if (setback.isPresent()) {
            return Optional.of(attention(Kind.UPGRADE_SET_BACK, server, 0, setback.get().version()));
        }
        return scout.known(server)
                .filter(next -> scout.isWorthTelling(server.id(), next.version()))
                .map(next -> attention(next.isReady() ? Kind.UPGRADE_READY : Kind.UPGRADE_WAITING, server,
                        next.software() ? next.missing() : 0, next.version()));
    }

    private static Attention attention(Kind kind, Server server, int count, String version) {
        return new Attention(kind, Optional.of(server.id()), Optional.empty(), Optional.empty(), count,
                Optional.of(version));
    }

    /** A modpack only works with the version of Minecraft that it is made for, so those servers wait for the modpack. */
    private Stream<Server> servers() {
        return fleet.all().stream().map(ServerNow::server).filter(server -> !shelf.hasModpack(server.id()));
    }
}
