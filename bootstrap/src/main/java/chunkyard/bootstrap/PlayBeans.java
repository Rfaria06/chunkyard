package chunkyard.bootstrap;

import java.time.InstantSource;

import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import chunkyard.core.activity.Diary;
import chunkyard.core.job.JobRunner;
import chunkyard.core.mod.ModShelf;
import chunkyard.core.player.ListFriends;
import chunkyard.core.player.ManagePlayers;
import chunkyard.core.player.PlayerBook;
import chunkyard.core.player.port.PlayerFiles;
import chunkyard.core.player.port.PlayerNotes;
import chunkyard.core.player.port.Profiles;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.server.port.ServerControl;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime;
import chunkyard.core.setting.GameRules;
import chunkyard.core.setting.ManageSettings;
import chunkyard.core.setting.port.SettingChanges;
import chunkyard.core.world.ManageWorlds;
import chunkyard.core.world.WorldShelf;

/** Builds everything that has to do with who plays on a server, how, and in which world. */
class PlayBeans {

    private final InstantSource clock = InstantSource.system();

    @Produces
    @Singleton
    PlayerBook playerBook(ServerFleet fleet, ServerProperties properties, PlayerFiles files, PlayerNotes notes,
            ServerControl control) {
        return new PlayerBook(fleet, properties, files, notes, control, clock);
    }

    @Produces
    @Singleton
    ManagePlayers managePlayers(ServerFleet fleet, PlayerBook book, Profiles profiles, Diary diary) {
        return new ManagePlayers(fleet, book, profiles, diary, clock);
    }

    @Produces
    @Singleton
    ListFriends listFriends(ServerFleet fleet, PlayerBook book) {
        return new ListFriends(fleet, book);
    }

    @Produces
    @Singleton
    WorldShelf worldShelf(ServerFolders folders, ServerProperties properties) {
        return new WorldShelf(folders, properties);
    }

    @Produces
    @Singleton
    ManageWorlds manageWorlds(ServerFleet fleet, WorldShelf shelf, JobRunner runner, Diary diary) {
        return new ManageWorlds(fleet, shelf, runner, diary);
    }

    @Produces
    @Singleton
    GameRules gameRules(ServerFleet fleet, WorldShelf shelf) {
        return new GameRules(fleet, shelf);
    }

    @Produces
    @Singleton
    ManageSettings manageSettings(ServerFleet fleet, ServerRuntime runtime, ServerProperties properties,
            ServerControl control, GameRules rules, ModShelf mods, SettingChanges changes, Diary diary) {
        return new ManageSettings(fleet, runtime, properties, control, rules, mods, changes, diary, clock);
    }
}
