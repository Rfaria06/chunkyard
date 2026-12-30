package chunkyard.bootstrap;

import java.time.InstantSource;

import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.enterprise.inject.Typed;
import jakarta.inject.Singleton;

import chunkyard.core.activity.Diary;
import chunkyard.core.backup.SafetyNet;
import chunkyard.core.file.ManageFiles;
import chunkyard.core.file.port.SyntaxCheck;
import chunkyard.core.job.JobRunner;
import chunkyard.core.job.port.Jobs;
import chunkyard.core.mod.ManageModpacks;
import chunkyard.core.mod.ManageMods;
import chunkyard.core.mod.ManageSources;
import chunkyard.core.mod.ModCatalogs;
import chunkyard.core.mod.ModChanges;
import chunkyard.core.mod.ModMover;
import chunkyard.core.mod.ModShelf;
import chunkyard.core.mod.ModUpdates;
import chunkyard.core.mod.ModpackCatalogs;
import chunkyard.core.mod.ModpackInstaller;
import chunkyard.core.mod.ModpackNews;
import chunkyard.core.mod.OpenPack;
import chunkyard.core.mod.port.JarReader;
import chunkyard.core.mod.port.KeyCheck;
import chunkyard.core.mod.port.ModCatalog;
import chunkyard.core.mod.port.ModpackCatalog;
import chunkyard.core.mod.port.PackFormat;
import chunkyard.core.mod.port.SourceKeys;
import chunkyard.core.server.CreateServer;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.server.port.MinecraftReleases;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime;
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
    ModShelf modShelf(ServerFolders folders, ModCatalogs catalog, JarReader jars) {
        return new ModShelf(folders, catalog, jars);
    }

    /** Every adapter says itself which place it is for. */
    @Produces
    @Singleton
    ModCatalogs modCatalogs(@Any Instance<ModCatalog> catalogs) {
        return new ModCatalogs(catalogs.stream().toList());
    }

    @Produces
    @Singleton
    ManageSources manageSources(SourceKeys keys, @Any Instance<KeyCheck> checks, Diary diary) {
        return new ManageSources(keys, checks.stream().toList(), diary);
    }

    @Produces
    @Singleton
    ModpackCatalogs modpackCatalogs(@Any Instance<ModpackCatalog> catalogs) {
        return new ModpackCatalogs(catalogs.stream().toList());
    }

    @Produces
    @Singleton
    ModpackInstaller modpackInstaller(ModpackCatalogs catalogs, ModCatalogs mods, ModShelf shelf, ServerPrograms programs,
            ServerFolders folders, WorldShelf worlds) {
        return new ModpackInstaller(catalogs, mods, shelf, programs, folders, worlds);
    }

    @Produces
    @Singleton
    ModpackNews modpackNews(ModShelf shelf, ModpackCatalogs catalogs, ServerFolders folders) {
        return new ModpackNews(shelf, catalogs, folders);
    }

    @Produces
    @Singleton
    ManageModpacks manageModpacks(ServerFleet fleet, ServerRuntime runtime, CreateServer createServer,
            ServerPrograms programs, ServerFolders folders, ModpackCatalogs catalogs, ModpackInstaller installer,
            ModpackNews news, ModShelf shelf, ModMover mover, ModChanges changes, SafetyNet net, JobRunner runner, Diary diary) {
        return new ManageModpacks(fleet, runtime, createServer, programs, folders, catalogs, installer, news, shelf, mover,
                changes, net, runner, diary, clock);
    }

    /** Only by its own type, as it is one of several that change a server when it starts. */
    @Produces
    @Singleton
    @Typed(ModChanges.class)
    ModChanges modChanges(ModShelf shelf, ModCatalogs catalog, ServerPrograms programs, ServerFolders folders,
            SafetyNet net, WorldShelf worlds, ServerProperties properties, ModpackInstaller installer, Diary diary) {
        return new ModChanges(shelf, catalog, programs, folders, net, worlds, new SettingMove(properties, worlds), installer,
                diary, clock);
    }

    @Produces
    @Singleton
    ModUpdates modUpdates(ServerFleet fleet, Jobs jobs, ModShelf shelf, ModCatalogs catalog, ServerPrograms programs,
            ModpackNews modpacks) {
        return new ModUpdates(fleet, jobs, shelf, catalog, programs, modpacks, clock);
    }

    @Produces
    @Singleton
    ManageMods manageMods(ServerFleet fleet, ModShelf shelf, ModCatalogs catalog, ServerPrograms programs,
            ServerRuntime runtime, Diary diary) {
        return new ManageMods(fleet, shelf, catalog, programs, runtime, diary);
    }

    @Produces
    @Singleton
    OpenPack openPack(ServerFleet fleet, ModShelf shelf, ServerPrograms programs, ServerFolders folders,
            ModpackCatalogs catalogs, PackFormat format) {
        return new OpenPack(fleet, shelf, programs, folders, catalogs, format);
    }

    @Produces
    @Singleton
    ManageFiles manageFiles(ServerFleet fleet, ServerFolders folders, ServerProperties properties, WorldShelf worlds,
            SyntaxCheck syntax, Diary diary) {
        return new ManageFiles(fleet, folders, properties, worlds, syntax, diary, clock);
    }
}
