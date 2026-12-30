package chunkyard.bootstrap;

import java.time.InstantSource;

import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import chunkyard.core.activity.Diary;
import chunkyard.core.backup.SafetyNet;
import chunkyard.core.job.JobRunner;
import chunkyard.core.job.port.Jobs;
import chunkyard.core.mod.ModCatalogs;
import chunkyard.core.mod.ModChanges;
import chunkyard.core.mod.ModMover;
import chunkyard.core.mod.ModShelf;
import chunkyard.core.server.FriendVersions;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.upgrade.ManageUpgrades;
import chunkyard.core.upgrade.UpgradeScout;
import chunkyard.core.upgrade.UpgradeWatch;

/** Builds everything that has to do with newer versions of Minecraft. */
class UpgradeBeans {

    private final InstantSource clock = InstantSource.system();

    @Produces
    @Singleton
    ModMover modMover(ModShelf shelf, ModCatalogs catalog) {
        return new ModMover(shelf, catalog);
    }

    @Produces
    @Singleton
    UpgradeScout upgradeScout(ServerPrograms programs, ModMover mover, SafetyNet net, ServerFolders folders) {
        return new UpgradeScout(programs, mover, net, folders, clock);
    }

    @Produces
    @Singleton
    UpgradeWatch upgradeWatch(ServerFleet fleet, Jobs jobs, UpgradeScout scout, ModShelf shelf, FriendVersions friends) {
        return new UpgradeWatch(fleet, jobs, scout, shelf, friends);
    }

    @Produces
    @Singleton
    ManageUpgrades manageUpgrades(ServerFleet fleet, ServerPrograms programs, UpgradeScout scout, ModMover mover,
            ModShelf shelf, ModChanges changes, SafetyNet net, JobRunner runner, FriendVersions friends,
            Diary diary) {
        return new ManageUpgrades(fleet, programs, scout, mover, shelf, changes, net, runner, friends, diary, clock);
    }
}
