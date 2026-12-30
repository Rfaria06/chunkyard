package chunkyard.core.server;

import java.time.Duration;
import java.time.InstantSource;
import java.util.List;
import java.util.concurrent.Executor;

import chunkyard.core.server.port.MinecraftReleases;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime;
import chunkyard.core.server.port.Servers;

/** A fleet that does not let a test wait for whole seconds, but long enough for a busy computer to keep up. */
public final class QuickFleet {

    private QuickFleet() {
    }

    public static ServerFleet of(Servers servers, ServerRuntime runtime, ServerFolders folders,
            MinecraftReleases releases, Executor threads, InstantSource clock) {
        return of(servers, runtime, folders, new ServerPrograms(releases, List.of(), folders, clock), StartChanges.NONE,
                threads, clock);
    }

    public static ServerFleet of(Servers servers, ServerRuntime runtime, ServerFolders folders, ServerPrograms programs,
            StartChanges changes, Executor threads, InstantSource clock) {
        return new ServerFleet(servers, runtime, folders, new ServerProperties(folders), programs, changes, threads, clock,
                Duration.ofMillis(20));
    }
}
