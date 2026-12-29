package chunkyard.bootstrap;

import java.time.InstantSource;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Disposes;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import chunkyard.core.server.ControlServer;
import chunkyard.core.server.CreateServer;
import chunkyard.core.server.OpenJoinPage;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ViewServers;
import chunkyard.core.server.port.MinecraftReleases;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime;
import chunkyard.core.server.port.Servers;
import io.quarkus.runtime.StartupEvent;
import io.smallrye.common.annotation.Identifier;

/** Builds everything that has to do with Minecraft servers. */
@Singleton
class ServerBeans {

    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private final InstantSource clock = InstantSource.system();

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
    ServerFleet fleet(Servers servers, ServerRuntime runtime, ServerFolders folders, MinecraftReleases releases) {
        return new ServerFleet(servers, runtime, folders, releases, threads, clock);
    }

    void resume(@Observes StartupEvent started, ServerFleet fleet) {
        fleet.resume();
    }

    /** Chunkyard is going down. Its threads end, and the servers go on. */
    void letGo(@Disposes ServerFleet fleet) {
        threads.shutdownNow();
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
    CreateServer createServer(ServerFleet fleet, ServerRuntime runtime, MinecraftReleases releases) {
        return new CreateServer(fleet, runtime, releases, clock);
    }

    @Produces
    @Singleton
    OpenJoinPage openJoinPage(ServerFleet fleet) {
        return new OpenJoinPage(fleet);
    }
}
