package chunkyard.core.backup;

import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneId;
import java.util.Optional;

import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.backup.Backup.Reason;
import chunkyard.core.job.Job;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobResult;
import chunkyard.core.job.JobRunner;
import chunkyard.core.job.JobRunner.Progress;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.Servers;
import chunkyard.core.world.WorldId;
import chunkyard.core.world.WorldShelf;

/** What the jobs around backups do. */
public final class BackupWork {

    private final ServerFleet fleet;
    private final BackupVault vault;
    private final SafetyNet net;
    private final WorldShelf shelf;
    private final Servers servers;
    private final BackupPlan plan;
    private final Diary diary;
    private final InstantSource clock;
    private final ZoneId zone;

    public BackupWork(ServerFleet fleet, BackupVault vault, SafetyNet net, WorldShelf shelf, Servers servers,
            BackupPlan plan, Diary diary, InstantSource clock, ZoneId zone) {
        this.fleet = fleet;
        this.vault = vault;
        this.net = net;
        this.shelf = shelf;
        this.servers = servers;
        this.plan = plan;
        this.diary = diary;
        this.clock = clock;
        this.zone = zone;
    }

    public void teach(JobRunner runner) {
        runner.teach(JobKind.BACK_UP, this::backUp);
        runner.teach(JobKind.GO_BACK, this::goBack);
        runner.teach(JobKind.CLEAN_UP, (_, progress) -> vault.cleanUp(
                fleet.all().stream().map(now -> now.server().id()).toList(), plan.keeping().rule(),
                servers.archived().stream().map(archived -> archived.server().id()).toList(), zone, progress));
        runner.teach(JobKind.DELETE_WORLD, this::deleteWorld);
        runner.teach(JobKind.CHECK, (_, progress) -> vault.check(progress));
    }

    private JobResult backUp(Job job, Progress progress) throws InterruptedException {
        ServerId server = job.server().orElseThrow();
        Reason reason = job.startedBy().isPresent() ? Reason.ASKED : Reason.PLAYED;
        return fleet.whileFilesStandStill(server, () -> save(server, reason, job.startedBy(), Optional.empty(), progress));
    }

    /**
     * The first half of the progress is about saving the current state, and the second about going back. An attempt
     * that Chunkyard could not finish may have replaced some files already, so the current state is not saved twice.
     */
    private JobResult goBack(Job job, Progress progress) throws InterruptedException {
        ServerId server = job.server().orElseThrow();
        Backup backup = vault.get(server, new BackupId(job.target().orElseThrow()));
        vault.requireIntact(backup);
        fleet.whileDown(server, () -> {
            if (!vault.hasSavedBeforeGoingBack(server, job.startedAt())) {
                save(server, Reason.BEFORE_GOING_BACK, job.startedBy(), Optional.of(backup.at()),
                        percent -> progress.reached(percent / 2));
            }
            return net.goBackTo(fleet.now(server).server(), backup.id(), percent -> progress.reached(50 + percent / 2));
        });
        diary.note(clock.instant(), job.startedBy(), Optional.of(fleet.now(server).server()), What.WENT_BACK, "", "",
                backup.at().toString());
        return new JobResult(0, 0, backup.size(), 0);
    }

    private JobResult deleteWorld(Job job, Progress progress) throws InterruptedException {
        ServerId server = job.server().orElseThrow();
        String folder = shelf.folderOf(server, new WorldId(job.target().orElseThrow()));
        return fleet.whileFilesStandStill(server, () -> {
            JobResult saved = save(server, Reason.BEFORE_DELETING_WORLD, job.startedBy(), Optional.empty(), progress);
            String name = shelf.nameOf(server, folder).orElse("");
            shelf.delete(server, folder);
            diary.note(clock.instant(), job.startedBy(), Optional.of(fleet.now(server).server()), What.WORLD_DELETED, name, "",
                    "");
            return saved;
        });
    }

    private JobResult save(ServerId id, Reason reason, Optional<String> madeBy, Optional<Instant> wentTo,
            Progress progress) {
        return net.save(fleet.now(id), reason, madeBy, wentTo, progress);
    }
}
