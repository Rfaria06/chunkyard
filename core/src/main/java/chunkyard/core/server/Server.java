package chunkyard.core.server;

import java.time.Instant;
import java.util.Optional;

/**
 * A Minecraft server as it was set up. What it is doing right now is its {@link ServerStatus}.
 *
 * @param java       the Java version it runs on
 * @param memory     everything the server may use, in megabytes
 * @param port       where friends reach it
 * @param owner      the name of the person who created it
 * @param wanted     whether it should be running, also after the computer was restarted
 * @param lastPlayed when somebody joined or left for the last time
 */
public record Server(ServerId id, String name, Picture picture, ServerKind kind, String version, int java, int memory,
        int port, JoinKey joinKey, String owner, boolean wanted, Optional<Instant> lastPlayed) {

    Server wanted(boolean wanted) {
        return new Server(id, name, picture, kind, version, java, memory, port, joinKey, owner, wanted, lastPlayed);
    }

    Server onPort(int port) {
        return new Server(id, name, picture, kind, version, java, memory, port, joinKey, owner, wanted, lastPlayed);
    }

    Server named(String name) {
        return new Server(id, name, picture, kind, version, java, memory, port, joinKey, owner, wanted, lastPlayed);
    }

    Server withMemory(int memory) {
        return new Server(id, name, picture, kind, version, java, memory, port, joinKey, owner, wanted, lastPlayed);
    }

    /** Never goes back in time, because a log can be read a second time. */
    Server playedAt(Instant time) {
        return lastPlayed.isPresent() && !time.isAfter(lastPlayed.get())
                ? this
                : new Server(id, name, picture, kind, version, java, memory, port, joinKey, owner, wanted, Optional.of(time));
    }
}
