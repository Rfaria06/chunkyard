package chunkyard.core.server;

import java.time.Duration;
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
 * @param daring     whether it may also get versions that are not finished yet
 * @param lastPlayed when somebody joined or left for the last time
 * @param played     how long somebody was playing until then, all in all
 */
public record Server(ServerId id, String name, Picture picture, ServerKind kind, String version, int java, int memory,
        int port, JoinKey joinKey, String owner, boolean wanted, boolean daring, Optional<Instant> lastPlayed,
        Duration played) {

    Server wanted(boolean wanted) {
        return new Server(id, name, picture, kind, version, java, memory, port, joinKey, owner, wanted, daring, lastPlayed,
                played);
    }

    Server daring(boolean daring) {
        return new Server(id, name, picture, kind, version, java, memory, port, joinKey, owner, wanted, daring, lastPlayed,
                played);
    }

    Server onPort(int port) {
        return new Server(id, name, picture, kind, version, java, memory, port, joinKey, owner, wanted, daring, lastPlayed,
                played);
    }

    Server named(String name) {
        return new Server(id, name, picture, kind, version, java, memory, port, joinKey, owner, wanted, daring, lastPlayed,
                played);
    }

    Server withJoinKey(JoinKey joinKey) {
        return new Server(id, name, picture, kind, version, java, memory, port, joinKey, owner, wanted, daring, lastPlayed,
                played);
    }

    Server withMemory(int memory) {
        return new Server(id, name, picture, kind, version, java, memory, port, joinKey, owner, wanted, daring, lastPlayed,
                played);
    }

    /** The same server with another version of Minecraft. */
    public Server onVersion(String version, int java) {
        return madeOf(kind, version, java);
    }

    /** The same server with something else to load its mods, because a modpack wants that. */
    public Server madeOf(ServerKind kind, String version, int java) {
        return new Server(id, name, picture, kind, version, java, memory, port, joinKey, owner, wanted, daring, lastPlayed,
                played);
    }

    /**
     * Never goes back in time, because a log can be read a second time.
     *
     * @param all whether somebody was playing all the time since the last one joined or left
     */
    Server playedAt(Instant time, boolean all) {
        if (lastPlayed.isPresent() && !time.isAfter(lastPlayed.get())) {
            return this;
        }
        return new Server(id, name, picture, kind, version, java, memory, port, joinKey, owner, wanted, daring, Optional.of(time),
                all && lastPlayed.isPresent() ? played.plus(Duration.between(lastPlayed.get(), time)) : played);
    }
}
