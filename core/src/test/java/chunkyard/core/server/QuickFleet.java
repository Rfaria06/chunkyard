package chunkyard.core.server;

import java.time.Duration;
import java.time.InstantSource;
import java.util.concurrent.Executor;

import chunkyard.core.server.port.MinecraftReleases;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime;
import chunkyard.core.server.port.Servers;

/** A fleet that does not let a test wait for whole seconds. */
public final class QuickFleet {

    private QuickFleet() {
    }

    public static ServerFleet of(Servers servers, ServerRuntime runtime, ServerFolders folders,
            MinecraftReleases releases, Executor threads, InstantSource clock) {
        return new ServerFleet(servers, runtime, folders, new ServerProperties(folders), releases, threads, clock, Duration.ofMillis(5));
    }
}
