package chunkyard.core.server;

import java.util.List;
import java.util.Optional;

import chunkyard.core.ErrorCode;

/**
 * What a server is doing right now.
 *
 * @param step     what is being done, only while preparing
 * @param players  the names of everyone playing, in the order they joined
 * @param paused   whether time stands still because nobody is there, only while online. Whoever joins ends that
 * @param problem  why the server is not running, only after a failure
 */
public record ServerStatus(ServerState state, Optional<Step> step, List<String> players, int maxPlayers,
        boolean paused, Optional<ErrorCode> problem) {

    public ServerStatus {
        players = List.copyOf(players);
    }

    static ServerStatus of(ServerState state) {
        return new ServerStatus(state, Optional.empty(), List.of(), 0, false, Optional.empty());
    }

    static ServerStatus preparing(Step step) {
        return new ServerStatus(ServerState.PREPARING, Optional.of(step), List.of(), 0, false, Optional.empty());
    }

    static ServerStatus online(List<String> players, int maxPlayers, boolean paused) {
        return new ServerStatus(ServerState.ONLINE, Optional.empty(), players, maxPlayers, paused, Optional.empty());
    }

    static ServerStatus failed(ErrorCode problem) {
        return new ServerStatus(ServerState.FAILED, Optional.empty(), List.of(), 0, false, Optional.of(problem));
    }

    /** @param version the other version of Minecraft that all of this is for. Empty if the server keeps the one it has */
    public record Step(What what, int percent, Optional<String> version) {

        public enum What {
            /** The files that somebody has brought from another server are put in place. */
            UNPACK,
            /** The modpack is downloaded, but not yet every mod in it. */
            MODPACK,
            /** Everything is backed up before something changes. */
            BACK_UP,
            /** Mods or plugins are exchanged, and Minecraft itself if it is another version. */
            CHANGE,
            /** The server did not start with the change, so it gets back what it had. */
            TAKE_BACK,
            /** The server did not start with a modpack, so it goes on without the mods that kept it from that. */
            LEAVE_OUT,
            /** Minecraft and what makes it take plugins or mods is downloaded. */
            MINECRAFT,
            JAVA,
            /** The installer of what loads the mods does its work. */
            INSTALL
        }
    }
}
