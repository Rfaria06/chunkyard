package chunkyard.core.backup;

import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import chunkyard.core.backup.Backup.Reason;
import chunkyard.core.backup.Backup.UsedWorld;
import chunkyard.core.job.Job;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobResult;
import chunkyard.core.job.JobRunner;
import chunkyard.core.job.JobRunner.Progress;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerNow;
import chunkyard.core.world.WorldId;
import chunkyard.core.world.WorldShelf;

/** What the jobs around backups do. */
public final class BackupWork {

    private final ServerFleet fleet;
    private final BackupVault vault;
    private final WorldShelf shelf;
    private final InstantSource clock;
    private final ZoneId zone;

    public BackupWork(ServerFleet fleet, BackupVault vault, WorldShelf shelf, InstantSource clock, ZoneId zone) {
        this.fleet = fleet;
        this.vault = vault;
        this.shelf = shelf;
        this.clock = clock;
        this.zone = zone;
    }

    public void teach(JobRunner runner) {
        runner.teach(JobKind.BACK_UP, this::backUp);
        runner.teach(JobKind.GO_BACK, this::goBack);
        runner.teach(JobKind.CLEAN_UP, (_, progress) -> vault.cleanUp(
                fleet.all().stream().map(now -> now.server().id()).toList(), zone, progress));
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
            List<String> otherWorlds = shelf.names(server).stream()
                    .filter(folder -> !folder.equals(backup.world().folder()))
                    .toList();
            vault.putBack(backup, otherWorlds, percent -> progress.reached(50 + percent / 2));
            return null;
        });
        return new JobResult(0, 0, backup.size(), 0);
    }

    private JobResult deleteWorld(Job job, Progress progress) throws InterruptedException {
        ServerId server = job.server().orElseThrow();
        String folder = shelf.folderOf(server, new WorldId(job.target().orElseThrow()));
        return fleet.whileFilesStandStill(server, () -> {
            JobResult saved = save(server, Reason.BEFORE_DELETING_WORLD, job.startedBy(), Optional.empty(), progress);
            shelf.delete(server, folder);
            return saved;
        });
    }

    private JobResult save(ServerId id, Reason reason, Optional<String> madeBy, Optional<Instant> wentTo,
            Progress progress) {
        ServerNow now = fleet.now(id);
        String world = shelf.inUse(id);
        Backup draft = new Backup(new BackupId(UUID.randomUUID()), id, clock.instant(), reason,
                new UsedWorld(world, shelf.nameOf(id, world)), now.status().players().size(), madeBy, wentTo, Optional.empty(), 0, false);
        return vault.save(draft, now.server(), progress);
    }
}
