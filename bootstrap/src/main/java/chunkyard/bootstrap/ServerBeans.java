package chunkyard.bootstrap;

import java.time.InstantSource;

import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import chunkyard.core.account.AccessBook;
import chunkyard.core.activity.Diary;
import chunkyard.core.arrival.ImportServer;
import chunkyard.core.arrival.Unpacking;
import chunkyard.core.mod.ModChanges;
import chunkyard.core.server.CheckConnection;
import chunkyard.core.server.ControlServer;
import chunkyard.core.server.CreateServer;
import chunkyard.core.server.FriendVersions;
import chunkyard.core.server.HealthWatch;
import chunkyard.core.server.OpenJoinPage;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.server.StartChanges;
import chunkyard.core.server.ViewServers;
import chunkyard.core.server.port.MinecraftReleases;
import chunkyard.core.server.port.OutsideView;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime;
import chunkyard.core.server.port.Servers;
import chunkyard.core.world.WorldShelf;
import io.smallrye.common.annotation.Identifier;

/** Builds everything that has to do with Minecraft servers. */
@Singleton
class ServerBeans {

    /** Every adapter that can run servers has a name, and the setting picks one. Nothing else knows which it is. */
    @Produces
    @Singleton
    ServerRuntime runtime(@Any Instance<ServerRuntime> runtimes,
            @ConfigProperty(name = "chunkyard.runtime", defaultValue = "docker") String name) {
        Instance<ServerRuntime> chosen = runtimes.select(Identifier.Literal.of(name));
        if (!chosen.isResolvable()) {
            throw new IllegalArgumentException(
                    "CHUNKYARD_RUNTIME is \"" + name + "\", but Chunkyard knows no way to run servers with that name");
        }
        return chosen.get();
    }

    @Produces
    @Singleton
    ServerProperties properties(ServerFolders folders) {
        return new ServerProperties(folders);
    }

    @Produces
    @Singleton
    ServerFleet fleet(Servers servers, ServerRuntime runtime, ServerFolders folders, ServerProperties properties,
            ServerPrograms programs, StartChanges changes, Background background) {
        return new ServerFleet(servers, runtime, folders, properties, programs, changes, background.threads(),
                InstantSource.system());
    }

    @Produces
    @Singleton
    HealthWatch healthWatch(ServerFleet fleet, ServerRuntime runtime, Background background) {
        return new HealthWatch(fleet, runtime, background.threads(), InstantSource.system());
    }

    @Produces
    @Singleton
    ViewServers viewServers(ServerFleet fleet, AccessBook access) {
        return new ViewServers(fleet, access);
    }

    @Produces
    @Singleton
    ControlServer controlServer(ServerFleet fleet, Diary diary) {
        return new ControlServer(fleet, diary);
    }

    @Produces
    @Singleton
    CreateServer createServer(ServerFleet fleet, ServerRuntime runtime, ServerPrograms programs, Diary diary) {
        return new CreateServer(fleet, runtime, programs, diary, InstantSource.system());
    }

    @Produces
    @Singleton
    CheckConnection checkConnection(ServerFleet fleet, OutsideView outside) {
        return new CheckConnection(fleet, outside);
    }

    @Produces
    @Singleton
    ImportServer importServer(ServerFleet fleet, CreateServer createServer, ServerRuntime runtime, ServerFolders folders) {
        return new ImportServer(fleet, createServer, runtime, folders, InstantSource.system());
    }

    /** What happens to a server when it starts: first what somebody has brought, and then its mods. */
    @Produces
    @Singleton
    StartChanges startChanges(ServerFolders folders, WorldShelf worlds, ModChanges mods) {
        return new Unpacking(folders, worlds, mods);
    }

    @Produces
    @Singleton
    FriendVersions friendVersions(MinecraftReleases releases) {
        return new FriendVersions(releases);
    }

    @Produces
    @Singleton
    OpenJoinPage openJoinPage(ServerFleet fleet, ServerProperties properties, FriendVersions versions) {
        return new OpenJoinPage(fleet, properties, versions);
    }
}
