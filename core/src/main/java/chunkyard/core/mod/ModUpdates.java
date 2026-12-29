package chunkyard.core.mod;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import chunkyard.core.mod.port.ModCatalog;
import chunkyard.core.mod.port.ModCatalog.Target;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.ServerPrograms;

/** Looks for newer versions of the mods on every server. It checks no permissions, so it is only for the use cases. */
public final class ModUpdates implements OtherTasks {

    private static final Logger LOG = System.getLogger(ModUpdates.class.getName());

    private static final int HOURS = 6;
    private static final Duration AFTER_FAILURE = Duration.ofMinutes(30);

    private final ServerFleet fleet;
    private final Jobs jobs;
    private final ModShelf shelf;
    private final ModCatalog catalog;
    private final ServerPrograms programs;
    private final ModpackNews modpacks;
    private final InstantSource clock;

    public ModUpdates(ServerFleet fleet, Jobs jobs, ModShelf shelf, ModCatalog catalog, ServerPrograms programs,
            ModpackNews modpacks, InstantSource clock) {
        this.fleet = fleet;
        this.jobs = jobs;
        this.shelf = shelf;
        this.catalog = catalog;
        this.programs = programs;
        this.modpacks = modpacks;
        this.clock = clock;
    }

    public void teach(JobRunner runner) {
        runner.teach(JobKind.LOOK_FOR_UPDATES, this::look);
    }

    private JobResult look(Job job, Progress progress) {
        Server server = fleet.now(job.server().orElseThrow()).server();
        shelf.recogniseAgain(server);
        progress.reached(30);
        modpacks.look(server);
        // What belongs to the modpack changes together with it.
        List<Release> releases = shelf.installed(server).stream().filter(mod -> !mod.packed())
                .map(Mod::release).flatMap(Optional::stream).toList();
        Map<String, Release> newer = releases.isEmpty() ? new HashMap<>()
                : new HashMap<>(catalog.fitting(Target.of(server), releases));
        releases.forEach(now -> newer.computeIfPresent(now.project(),
                (_, newest) -> newest.published().isAfter(now.published()) ? newest : null));
        progress.reached(70);
        shelf.found(server, new Updates(Optional.of(clock.instant()), newer, newerBuild(server)));
        return JobResult.found(count(server) + (modpacks.newer(server.id()).isPresent() ? 1 : 0));
    }

    private Optional<String> newerBuild(Server server) {
        try {
            return programs.newerBuild(server);
        } catch (ChunkyardException e) {
            LOG.log(Level.WARNING, "Could not find out whether the software of " + server.name() + " is up to date", e);
            return Optional.empty();
        }
    }

    /** How many updates nobody has asked for yet, including the one of what loads the mods. */
    private int count(Server server) {
        List<Mod> installed = shelf.installed(server);
        Changes changes = shelf.changes(server.id());
        Updates updates = shelf.updates(server);
        List<Mod> later = changes.madeTo(installed);
        int mods = (int) installed.stream()
                .filter(mod -> !changes.wishes().containsKey(mod.file()))
                .filter(mod -> updates.of(mod, later).isPresent())
                .count();
        boolean software = !changes.software() && updates.software()
                .filter(newest -> !programs.build(server.id()).equals(Optional.of(newest))).isPresent();
        return mods + (software ? 1 : 0);
    }

    @Override
    public List<ScheduledTask> tasks(List<JobNow> running) {
        return modded().map(server -> {
            Optional<ServerId> id = Optional.of(server.id());
            Optional<Job> last = jobs.lastEnded(JobKind.LOOK_FOR_UPDATES, id);
            // Nothing is known anymore after the server got another version of Minecraft or of its modpack.
            boolean known = shelf.updates(server).lookedAt().isPresent()
                    && (shelf.modpack(server.id()).isEmpty() || modpacks.isKnown(server.id()));
            Instant next = last.filter(job -> known || job.end().orElseThrow().outcome() == Outcome.FAILED)
                    .map(job -> job.startedAt().plus(
                            job.end().orElseThrow().outcome() == Outcome.FAILED ? AFTER_FAILURE : Duration.ofHours(HOURS)))
                    // It is due already.
                    .orElse(Instant.EPOCH);
            return new ScheduledTask("look-for-updates-" + server.id(), JobKind.LOOK_FOR_UPDATES, id, Rhythm.ALL_DAY,
                    HOURS, Optional.of(next), running.stream()
                            .filter(now -> now.job().kind() == JobKind.LOOK_FOR_UPDATES && now.job().server().equals(id))
                            .findFirst(), last);
        }).toList();
    }

    @Override
    public List<Attention> attention() {
        return modded().flatMap(server -> Stream.concat(aboutModpack(server).stream(), aboutMods(server).stream())).toList();
    }

    private Optional<Attention> aboutModpack(Server server) {
        Optional<UpgradeSetback> setback = shelf.modpackSetback(server.id());
        if (setback.isPresent()) {
            return Optional.of(attention(Kind.MODPACK_SET_BACK, server, 0, Optional.of(setback.get().version())));
        }
        return modpacks.newer(server.id())
                .filter(newer -> modpacks.isWorthTelling(server.id(), newer))
                .map(newer -> attention(Kind.MODPACK_UPDATE, server, 0, Optional.of(newer.number())));
    }

    private Optional<Attention> aboutMods(Server server) {
        if (shelf.setback(server.id()).isPresent()) {
            return Optional.of(attention(Kind.MODS_SET_BACK, server, 0, Optional.empty()));
        }
        int count = count(server);
        return count == 0 ? Optional.empty() : Optional.of(attention(Kind.UPDATES, server, count, Optional.empty()));
    }

    private static Attention attention(Kind kind, Server server, int count, Optional<String> version) {
        return new Attention(kind, Optional.of(server.id()), Optional.empty(), Optional.empty(), count, version);
    }

    private Stream<Server> modded() {
        return fleet.all().stream().map(ServerNow::server).filter(server -> server.kind().extras().isPresent());
    }
}
