package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.player.Ban;
import chunkyard.core.player.ManagePlayers;
import chunkyard.core.player.Player;
import chunkyard.core.player.PlayerId;
import chunkyard.core.player.PlayerList;
import chunkyard.core.player.Role;
import chunkyard.core.server.ServerId;

/** Every change also works while the server is off, and answers with everybody as they are afterwards. */
@Path("/api/v1/servers/{id}/players")
class PlayersResource {

    private final ManagePlayers players;
    private final CurrentActor actor;

    PlayersResource(ManagePlayers players, CurrentActor actor) {
        this.players = players;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "listPlayers", summary = "Everybody who can join a server, played there or is banned")
    public PlayersView list(@PathParam("id") UUID server) {
        return PlayersView.of(players.list(actor.get(), new ServerId(server)));
    }

    @POST
    @Operation(operationId = "addPlayer", summary = "Let somebody join")
    public PlayersView add(@PathParam("id") UUID server, Name name) {
        return PlayersView.of(players.add(actor.get(), new ServerId(server), name.name() == null ? "" : name.name()));
    }

    @DELETE
    @Path("{player}")
    @Operation(operationId = "removePlayer", summary = "Do not let somebody join anymore",
            description = "They also lose their role, and have to leave if they are playing.")
    public PlayersView remove(@PathParam("id") UUID server, @PathParam("player") UUID player) {
        return PlayersView.of(players.remove(actor.get(), new ServerId(server), new PlayerId(player)));
    }

    @PUT
    @Path("{player}/role")
    @Operation(operationId = "setRole", summary = "Choose what somebody may do in the game",
            description = """
                    A moderator can look after people, for example kick and teleport them. An operator can use every \
                    command.""")
    public PlayersView setRole(@PathParam("id") UUID server, @PathParam("player") UUID player, NewRole role) {
        return PlayersView.of(players.setRole(actor.get(), new ServerId(server), new PlayerId(player),
                role.role() == null ? Role.PLAYER : role.role()));
    }

    @POST
    @Path("{player}/kick")
    @Operation(operationId = "kickPlayer", summary = "Throw somebody out who is playing",
            description = "They can join again right away.")
    public PlayersView kick(@PathParam("id") UUID server, @PathParam("player") UUID player, Reason reason) {
        return PlayersView.of(players.kick(actor.get(), new ServerId(server), new PlayerId(player),
                reason.reason() == null ? "" : reason.reason()));
    }

    @PUT
    @Path("{player}/ban")
    @Operation(operationId = "banPlayer", summary = "Ban somebody",
            description = "For somebody who is banned already, this only changes when the ban ends.")
    public PlayersView ban(@PathParam("id") UUID server, @PathParam("player") UUID player, NewBan ban) {
        return PlayersView.of(players.ban(actor.get(), new ServerId(server), new PlayerId(player),
                ban.reason() == null ? "" : ban.reason(), Optional.ofNullable(ban.until())));
    }

    @DELETE
    @Path("{player}/ban")
    @Operation(operationId = "endBan", summary = "End the ban of somebody")
    public PlayersView pardon(@PathParam("id") UUID server, @PathParam("player") UUID player) {
        return PlayersView.of(players.pardon(actor.get(), new ServerId(server), new PlayerId(player)));
    }

    @Schema(name = "PlayerName", requiredProperties = {"name"})
    record Name(@Schema(description = "Their name in Minecraft") String name) {
    }

    @Schema(name = "PlayerRole", requiredProperties = {"role"})
    record NewRole(Role role) {
    }

    @Schema(name = "KickReason")
    record Reason(@Schema(description = "What they read, up to 100 characters") String reason) {
    }

    @Schema(name = "NewBan")
    record NewBan(@Schema(description = "What they read when they try to join, up to 100 characters") String reason,
            @Schema(description = "The ban only ends when somebody ends it if this is left out") Instant until) {
    }

    @Schema(name = "Players", requiredProperties = {"open", "players"})
    record PlayersView(
            @Schema(description = "Whether everyone who has the address can join, and not only those who are allowed")
            boolean open, @Schema(description = "By name") List<PlayerView> players) {

        private static PlayersView of(PlayerList list) {
            return new PlayersView(list.open(), list.players().stream().map(PlayerView::of).toList());
        }
    }

    @Schema(name = "Player", requiredProperties = {"id", "name", "role", "allowed", "playing"})
    record PlayerView(@Schema(description = "Stays the same when they change their name") UUID id, String name, Role role,
            @Schema(description = "Whether they are on the list of people who can join") boolean allowed,
            boolean playing, @Schema(description = "When they joined or left for the last time") Instant lastSeen,
            BanView ban) {

        private static PlayerView of(Player player) {
            return new PlayerView(player.profile().id().value(), player.profile().name(), player.role(),
                    player.allowed(), player.playing(), player.lastSeen().orElse(null),
                    player.ban().map(BanView::of).orElse(null));
        }
    }

    @Schema(name = "Ban", requiredProperties = {"reason", "since"})
    record BanView(@Schema(description = "Empty if nobody gave one") String reason, Instant since,
            @Schema(description = "Left out if somebody has to end it") Instant until) {

        private static BanView of(Ban ban) {
            return new BanView(ban.reason(), ban.since(), ban.until().orElse(null));
        }
    }
}
