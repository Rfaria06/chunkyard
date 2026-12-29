package chunkyard.core.backup;

import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import chunkyard.core.Playground;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobRunner;
import chunkyard.core.server.ServerId;
import chunkyard.core.world.WorldShelf;

/** Backups for tests outside of this package. */
public final class BackupTestVault {

    public final JobRunner runner;
    private final BackupVault vault;

    public BackupTestVault(Playground ground, WorldShelf shelf, ZoneId zone) {
        vault = new BackupVault(new InMemoryStorage(), ground.folders);
        runner = new JobRunner(new InMemoryJobs(), ground.threads, () -> ground.runtime.now);
        new BackupWork(ground.fleet, vault, shelf, () -> ground.runtime.now, zone).teach(runner);
    }

    public List<Backup> backups(ServerId server) {
        return vault.of(server);
    }

    public void goBack(ServerId server, Backup backup) {
        runner.start(JobKind.GO_BACK, Optional.of(server), Optional.of(backup.id().value()), Optional.empty());
    }
}
