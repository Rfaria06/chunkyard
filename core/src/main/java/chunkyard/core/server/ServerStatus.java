package chunkyard.core.server;

import java.util.List;
import java.util.Optional;

import chunkyard.core.ErrorCode;

/**
 * What a server is doing right now.
 *
 * @param download what is being downloaded, only while preparing
 * @param players  the names of everyone playing, in the order they joined
 * @param problem  why the server is not running, only after a failure
 */
public record ServerStatus(ServerState state, Optional<Download> download, List<String> players, int maxPlayers,
        Optional<ErrorCode> problem) {

    public ServerStatus {
        players = List.copyOf(players);
    }

    static ServerStatus of(ServerState state) {
        return new ServerStatus(state, Optional.empty(), List.of(), 0, Optional.empty());
    }

    static ServerStatus downloading(Download.What what, int percent) {
        return new ServerStatus(ServerState.PREPARING, Optional.of(new Download(what, percent)), List.of(), 0,
                Optional.empty());
    }

    static ServerStatus online(List<String> players, int maxPlayers) {
        return new ServerStatus(ServerState.ONLINE, Optional.empty(), players, maxPlayers, Optional.empty());
    }

    static ServerStatus failed(ErrorCode problem) {
        return new ServerStatus(ServerState.FAILED, Optional.empty(), List.of(), 0, Optional.of(problem));
    }

    public record Download(What what, int percent) {

        public enum What {
            MINECRAFT, JAVA
        }
    }
}
