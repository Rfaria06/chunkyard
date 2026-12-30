package chunkyard.core.backup;

import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import chunkyard.core.Playground;
import chunkyard.core.installation.port.Settings;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobRunner;
import chunkyard.core.server.ServerId;
import chunkyard.core.world.WorldShelf;

/** Backups for tests outside of this package. */
public final class BackupTestVault {

    public final JobRunner runner;
    public final InMemoryJobs jobs = new InMemoryJobs();
    public final SafetyNet net;
    private final BackupVault vault;

    public BackupTestVault(Playground ground, WorldShelf shelf, ZoneId zone) {
        this(ground, new BackupVault(new InMemoryStorage(), ground.folders), shelf, zone);
    }

    public BackupTestVault(Playground ground, BackupVault vault, WorldShelf shelf, ZoneId zone) {
        this.vault = vault;
        runner = new JobRunner(jobs, ground.threads, () -> ground.runtime.now);
        net = new SafetyNet(vault, shelf, ground.programs, () -> ground.runtime.now);
        new BackupWork(ground.fleet, vault, net, shelf, ground.servers, new BackupPlan(new NoSettings()), ground.diary,
                () -> ground.runtime.now, zone).teach(runner);
    }

    private static final class NoSettings implements Settings {

        @Override
        public Optional<String> get(String name) {
            return Optional.empty();
        }

        @Override
        public void set(String name, String value) {
            throw new UnsupportedOperationException();
        }
    }

    public List<Backup> backups(ServerId server) {
        return vault.of(server);
    }

    public void delete(ServerId server, Backup backup) {
        vault.delete(server, backup.id());
    }

    public void goBack(ServerId server, Backup backup) {
        runner.start(JobKind.GO_BACK, Optional.of(server), Optional.of(backup.id().value()), Optional.empty());
    }
}
