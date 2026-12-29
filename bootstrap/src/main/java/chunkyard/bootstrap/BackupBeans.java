package chunkyard.bootstrap;

import java.time.InstantSource;
import java.time.ZoneId;
import java.util.List;

import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import chunkyard.core.backup.BackupVault;
import chunkyard.core.backup.BackupWork;
import chunkyard.core.backup.ManageBackups;
import chunkyard.core.backup.ManageTasks;
import chunkyard.core.backup.SafetyNet;
import chunkyard.core.backup.Timetable;
import chunkyard.core.backup.port.BackupStorage;
import chunkyard.core.installation.port.Settings;
import chunkyard.core.job.JobRunner;
import chunkyard.core.job.port.Jobs;
import chunkyard.core.mod.ModUpdates;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.upgrade.UpgradeWatch;
import chunkyard.core.world.WorldShelf;
import io.smallrye.common.annotation.Identifier;

/** Builds everything that has to do with backups and with what Chunkyard does on its own. */
class BackupBeans {

    private final InstantSource clock = InstantSource.system();
    /** What the setting TZ says, which is UTC in a container unless somebody changed it. */
    private final ZoneId zone = ZoneId.systemDefault();

    /** Every adapter that can keep backups has a name, and the setting picks one. */
    @Produces
    @Singleton
    BackupVault vault(@Any Instance<BackupStorage> storages, ServerFolders folders,
            @ConfigProperty(name = "chunkyard.backups", defaultValue = "disk") String name) {
        Instance<BackupStorage> chosen = storages.select(Identifier.Literal.of(name));
        if (!chosen.isResolvable()) {
            throw new IllegalArgumentException(
                    "CHUNKYARD_BACKUPS is \"" + name + "\", but Chunkyard can only keep backups on \"disk\" or in \"s3\"");
        }
        return new BackupVault(chosen.get(), folders);
    }

    @Produces
    @Singleton
    SafetyNet safetyNet(BackupVault vault, WorldShelf shelf, ServerPrograms programs) {
        return new SafetyNet(vault, shelf, programs, clock);
    }

    @Produces
    @Singleton
    JobRunner runner(Jobs jobs, ServerFleet fleet, BackupVault vault, SafetyNet net, WorldShelf shelf, ModUpdates updates,
            UpgradeWatch upgrades, Background background) {
        JobRunner runner = new JobRunner(jobs, background.threads(), clock);
        new BackupWork(fleet, vault, net, shelf, zone).teach(runner);
        updates.teach(runner);
        upgrades.teach(runner);
        return runner;
    }

    @Produces
    @Singleton
    Timetable timetable(ServerFleet fleet, BackupVault vault, JobRunner runner, Jobs jobs, Settings settings,
            UpgradeWatch upgrades, ModUpdates updates) {
        return new Timetable(fleet, vault, runner, jobs, settings, List.of(upgrades, updates), clock, zone);
    }

    @Produces
    @Singleton
    ManageBackups manageBackups(ServerFleet fleet, BackupVault vault, JobRunner runner, Timetable timetable) {
        return new ManageBackups(fleet, vault, runner, timetable);
    }

    @Produces
    @Singleton
    ManageTasks manageTasks(Timetable timetable, JobRunner runner, Jobs jobs) {
        return new ManageTasks(timetable, runner, jobs);
    }
}
