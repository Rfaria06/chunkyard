package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.server.Health;
import chunkyard.core.server.Health.Trouble;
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
        Status status,
        @Schema(description = """
                How well it has been running over the last minute. Only there while it is online, and not in its first \
                moments""") HealthView health) {

    static ServerView of(ServerNow now, Addresses addresses) {
        Server server = now.server();
        return new ServerView(server.id().value(), server.name(), server.picture(), server.kind(), server.version(),
                server.java(), server.memory(), addresses.forPort(server.port()), server.port(),
                "/join/" + server.joinKey().value(), server.lastPlayed().orElse(null), Status.of(now.status()),
                now.health().map(HealthView::of).orElse(null));
    }

    @Schema(name = "ServerStatus", requiredProperties = {"state", "players", "maxPlayers", "paused"})
    record Status(ServerState state,
            @Schema(description = "What is being done, only while preparing") StepView step,
            List<String> players, int maxPlayers,
            @Schema(description = """
                    Whether time stands still because nobody is there, only while it is online. It goes on as soon as somebody \
                    joins""") boolean paused,
            @Schema(description = "Why the server is not running, only after a failure") ApiError problem) {

        static Status of(ServerStatus status) {
            return new Status(status.state(),
                    status.step().map(step -> new StepView(step.what(), step.percent(), step.version().orElse(null))).orElse(null),
                    status.players(), status.maxPlayers(), status.paused(),
                    status.problem().map(ApiError::of).orElse(null));
        }
    }

    @Schema(name = "ServerHealth", requiredProperties = {"processor", "ofComputer", "memory", "mostMemory", "memoryShort",
            "speed"})
    record HealthView(
            @Schema(description = """
                    How busy the one part of the game is that everything else waits for, in percent of the most it can be. It \
                    can only use one core of the processor""") int processor,
            @Schema(description = "How much of the computer's whole processor the server uses, in percent") int ofComputer,
            @Schema(description = "How much it uses, in megabytes. Java keeps what it once had, so this rarely goes down")
            int memory,
            @Schema(description = "How much it can use, in megabytes. Another amount can wait for its next start")
            int mostMemory,
            @Schema(description = "Whether it would run better or safer with more memory") boolean memoryShort,
            @Schema(description = "How fast time goes by in the game, in percent of what it should") int speed,
            @Schema(description = "What slows the game down. Left out while it is running well") Trouble trouble) {

        private static HealthView of(Health health) {
            return new HealthView(health.processor(), health.ofComputer(), health.memory(), health.mostMemory(),
                    health.memoryShort(), health.speed(), health.trouble().orElse(null));
        }
    }

    @Schema(name = "PreparationStep", requiredProperties = {"what", "percent"})
    record StepView(Step.What what, int percent,
            @Schema(description = "The other version of Minecraft that this is for, if the server gets one") String version) {
    }
}
