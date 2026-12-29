package chunkyard.bootstrap;

import java.time.InstantSource;

import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import org.eclipse.microprofile.config.inject.ConfigProperty;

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
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime;
import chunkyard.core.server.port.Servers;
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
    ViewServers viewServers(ServerFleet fleet) {
        return new ViewServers(fleet);
    }

    @Produces
    @Singleton
    ControlServer controlServer(ServerFleet fleet) {
        return new ControlServer(fleet);
    }

    @Produces
    @Singleton
    CreateServer createServer(ServerFleet fleet, ServerRuntime runtime, ServerPrograms programs) {
        return new CreateServer(fleet, runtime, programs, InstantSource.system());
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
