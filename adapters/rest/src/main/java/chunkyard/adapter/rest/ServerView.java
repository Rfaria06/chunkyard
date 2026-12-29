package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.server.Picture;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.ServerStatus;
import chunkyard.core.server.ServerStatus.Step;

@Schema(name = "Server", requiredProperties = {"id", "name", "picture", "kind", "version", "java", "memory", "address", "port",
        "joinPage", "status"})
record ServerView(UUID id, String name, Picture picture, ServerKind kind, String version, int java,
        @Schema(description = "In megabytes") int memory,
        @Schema(description = "What friends type into Minecraft") String address,
        @Schema(description = "The TCP port of this server. The address leaves it out if it is the usual one") int port,
        @Schema(description = "Path of the page for friends, which needs no sign-in") String joinPage,
        @Schema(description = "When somebody joined or left for the last time") Instant lastPlayed,
        Status status) {

    static ServerView of(ServerNow now, Addresses addresses) {
        Server server = now.server();
        return new ServerView(server.id().value(), server.name(), server.picture(), server.kind(), server.version(),
                server.java(), server.memory(), addresses.forPort(server.port()), server.port(),
                "/join/" + server.joinKey().value(), server.lastPlayed().orElse(null), Status.of(now.status()));
    }

    @Schema(name = "ServerStatus", requiredProperties = {"state", "players", "maxPlayers"})
    record Status(ServerState state,
            @Schema(description = "What is being done, only while preparing") StepView step,
            List<String> players, int maxPlayers,
            @Schema(description = "Why the server is not running, only after a failure") ApiError problem) {

        static Status of(ServerStatus status) {
            return new Status(status.state(),
                    status.step().map(step -> new StepView(step.what(), step.percent(), step.version().orElse(null))).orElse(null),
                    status.players(), status.maxPlayers(), status.problem().map(ApiError::of).orElse(null));
        }
    }

    @Schema(name = "PreparationStep", requiredProperties = {"what", "percent"})
    record StepView(Step.What what, int percent,
            @Schema(description = "The other version of Minecraft that this is for, if the server gets one") String version) {
    }
}
