package chunkyard.adapter.rest;

import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import chunkyard.core.player.ManagePlayers;
import chunkyard.core.player.Profile;

/** Everybody who has Minecraft, whether or not they play here. */
@Path("/api/v1/minecraft-players/{name}")
class ProfilesResource {

    private final ManagePlayers players;
    private final CurrentActor actor;

    ProfilesResource(ManagePlayers players, CurrentActor actor) {
        this.players = players;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "findMinecraftPlayer", summary = "Look somebody up by their Minecraft name")
    public ProfileView find(@PathParam("name") String name) {
        Profile profile = players.find(actor.get(), name);
        return new ProfileView(profile.id().value(), profile.name());
    }

    @GET
    @Path("skin")
    @Produces("image/png")
    @APIResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "image/png",
            schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @Operation(operationId = "getSkin", summary = "What somebody wears in Minecraft",
            description = "The usual picture for skins, with the front of the head 8 pixels from the left and the top.")
    public byte[] skin(@PathParam("name") String name) {
        return players.skin(actor.get(), name);
    }

    @Schema(name = "MinecraftPlayer", requiredProperties = {"id", "name"})
    record ProfileView(UUID id, @Schema(description = "As they write it themselves") String name) {
    }
}
