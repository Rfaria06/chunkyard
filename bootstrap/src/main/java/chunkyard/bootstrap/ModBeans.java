package chunkyard.bootstrap;

import java.time.InstantSource;

import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import chunkyard.core.backup.SafetyNet;
import chunkyard.core.file.ManageFiles;
import chunkyard.core.file.port.SyntaxCheck;
import chunkyard.core.job.port.Jobs;
import chunkyard.core.mod.ManageMods;
import chunkyard.core.mod.ModChanges;
import chunkyard.core.mod.ModShelf;
import chunkyard.core.mod.ModUpdates;
import chunkyard.core.mod.OpenPack;
import chunkyard.core.mod.port.JarReader;
import chunkyard.core.mod.port.ModCatalog;
import chunkyard.core.mod.port.PackFormat;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.server.port.MinecraftReleases;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerSoftware;
import chunkyard.core.setting.SettingMove;
import chunkyard.core.world.WorldShelf;

/** Builds everything that has to do with what is in the folder of a server: programs, mods and other files. */
class ModBeans {

    private final InstantSource clock = InstantSource.system();

    /** Every adapter says itself for which kind of server it is. */
    @Produces
    @Singleton
    ServerPrograms programs(MinecraftReleases releases, @Any Instance<ServerSoftware> software, ServerFolders folders) {
        return new ServerPrograms(releases, software.stream().toList(), folders, clock);
    }

    @Produces
    @Singleton
    ModShelf modShelf(ServerFolders folders, ModCatalog catalog, JarReader jars) {
        return new ModShelf(folders, catalog, jars);
    }

    @Produces
    @Singleton
    ModChanges modChanges(ModShelf shelf, ModCatalog catalog, ServerPrograms programs, ServerFolders folders,
            SafetyNet net, WorldShelf worlds, ServerProperties properties) {
        return new ModChanges(shelf, catalog, programs, folders, net, worlds, new SettingMove(properties, worlds), clock);
    }

    @Produces
    @Singleton
    ModUpdates modUpdates(ServerFleet fleet, Jobs jobs, ModShelf shelf, ModCatalog catalog, ServerPrograms programs) {
        return new ModUpdates(fleet, jobs, shelf, catalog, programs, clock);
    }

    @Produces
    @Singleton
    ManageMods manageMods(ServerFleet fleet, ModShelf shelf, ModCatalog catalog, ServerPrograms programs) {
        return new ManageMods(fleet, shelf, catalog, programs);
    }

    @Produces
    @Singleton
    OpenPack openPack(ServerFleet fleet, ModShelf shelf, ServerPrograms programs, ServerFolders folders,
            PackFormat format) {
        return new OpenPack(fleet, shelf, programs, folders, format);
    }

    @Produces
    @Singleton
    ManageFiles manageFiles(ServerFleet fleet, ServerFolders folders, ServerProperties properties, WorldShelf worlds,
            SyntaxCheck syntax) {
        return new ManageFiles(fleet, folders, properties, worlds, syntax, clock);
    }
}
