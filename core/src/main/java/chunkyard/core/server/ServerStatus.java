package chunkyard.core.server;

import java.util.List;
import java.util.Optional;

import chunkyard.core.ErrorCode;

/**
 * What a server is doing right now.
 *
 * @param step     what is being done, only while preparing
 * @param players  the names of everyone playing, in the order they joined
 * @param problem  why the server is not running, only after a failure
 */
public record ServerStatus(ServerState state, Optional<Step> step, List<String> players, int maxPlayers,
        Optional<ErrorCode> problem) {

    public ServerStatus {
        players = List.copyOf(players);
    }

    static ServerStatus of(ServerState state) {
        return new ServerStatus(state, Optional.empty(), List.of(), 0, Optional.empty());
    }

    static ServerStatus preparing(Step.What what, int percent) {
        return new ServerStatus(ServerState.PREPARING, Optional.of(new Step(what, percent)), List.of(), 0,
                Optional.empty());
    }

    static ServerStatus online(List<String> players, int maxPlayers) {
        return new ServerStatus(ServerState.ONLINE, Optional.empty(), players, maxPlayers, Optional.empty());
    }

    static ServerStatus failed(ErrorCode problem) {
        return new ServerStatus(ServerState.FAILED, Optional.empty(), List.of(), 0, Optional.of(problem));
    }

    public record Step(What what, int percent) {

        public enum What {
            /** Everything is backed up before something changes. */
            BACK_UP,
            /** Mods or plugins are exchanged. */
            CHANGE,
            /** The server did not start with the change, so it gets back what it had. */
            TAKE_BACK,
            /** Minecraft and what makes it take plugins or mods is downloaded. */
            MINECRAFT,
            JAVA
        }
    }
}
