package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.server.Picture;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.ServerStatus;
import chunkyard.core.server.ServerStatus.Download;

@Schema(name = "Server", requiredProperties = {"id", "name", "picture", "version", "java", "memory", "address", "joinPage",
        "status"})
record ServerView(UUID id, String name, Picture picture, String version, int java,
        @Schema(description = "In megabytes") int memory,
        @Schema(description = "What friends type into Minecraft") String address,
        @Schema(description = "Path of the page for friends, which needs no sign-in") String joinPage,
        @Schema(description = "When somebody joined or left for the last time") Instant lastPlayed,
        Status status) {

    static ServerView of(ServerNow now, Addresses addresses) {
        Server server = now.server();
        return new ServerView(server.id().value(), server.name(), server.picture(), server.version(), server.java(),
                server.memory(), addresses.forPort(server.port()), "/join/" + server.joinKey().value(),
                server.lastPlayed().orElse(null), Status.of(now.status()));
    }

    @Schema(name = "ServerStatus", requiredProperties = {"state", "players", "maxPlayers"})
    record Status(ServerState state,
            @Schema(description = "What is being downloaded, only while preparing") DownloadView download,
            List<String> players, int maxPlayers,
            @Schema(description = "Why the server is not running, only after a failure") ApiError problem) {

        static Status of(ServerStatus status) {
            return new Status(status.state(),
                    status.download().map(download -> new DownloadView(download.what(), download.percent())).orElse(null),
                    status.players(), status.maxPlayers(), status.problem().map(ApiError::of).orElse(null));
        }
    }

    @Schema(name = "Download", requiredProperties = {"what", "percent"})
    record DownloadView(Download.What what, int percent) {
    }
}
