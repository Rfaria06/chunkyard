package chunkyard.adapter.rest;

import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;

import chunkyard.core.server.Picture;
import chunkyard.core.server.ServerId;
import chunkyard.core.world.ManageWorlds;
import chunkyard.core.world.World;
import chunkyard.core.world.WorldId;
import io.smallrye.common.annotation.RunOnVirtualThread;

@Path("/api/v1/servers/{id}/worlds")
class WorldsResource {

    private final ManageWorlds worlds;
    private final CurrentActor actor;

    WorldsResource(ManageWorlds worlds, CurrentActor actor) {
        this.worlds = worlds;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "listWorlds", summary = "Every world of a server, first the one in use")
    public List<WorldView> list(@PathParam("id") UUID server) {
        return worlds.list(actor.get(), new ServerId(server)).stream().map(WorldView::of).toList();
    }

    @POST
    @Operation(operationId = "createWorld", summary = "Add a new world",
            description = "The server goes on with the one it has until you use the new one.")
    public WorldView create(@PathParam("id") UUID server, Wish wish) {
        return WorldView.of(worlds.create(actor.get(), new ServerId(server), wish.name() == null ? "" : wish.name(),
                Optional.ofNullable(wish.seed())));
    }

    @POST
    @Path("upload")
    @Consumes("application/zip")
    @RunOnVirtualThread
    @RequestBody(content = @Content(mediaType = "application/zip",
            schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @Operation(operationId = "uploadWorld", summary = "Add a world out of a zip",
            description = "The zip can be the folder of a world, or anything that has one in it, such as a whole server.")
    public WorldView upload(@PathParam("id") UUID server,
            @Schema(description = "It keeps the name it has if this is left out") @QueryParam("name") String name,
            InputStream zip) {
        return WorldView.of(worlds.upload(actor.get(), new ServerId(server), Optional.ofNullable(name), zip));
    }

    @PUT
    @Path("{world}/name")
    @Operation(operationId = "renameWorld", summary = "Give a world another name")
    public WorldView rename(@PathParam("id") UUID server, @PathParam("world") UUID world, Name name) {
        return WorldView.of(worlds.rename(actor.get(), new ServerId(server), new WorldId(world),
                name.name() == null ? "" : name.name()));
    }

    @POST
    @Path("{world}/use")
    @Operation(operationId = "useWorld", summary = "Play another world",
            description = """
                    Answers at once. A server that is online restarts for it, and whoever is playing gets a countdown \
                    first. The world from before stays as it is.""")
    public List<WorldView> use(@PathParam("id") UUID server, @PathParam("world") UUID world) {
        return worlds.use(actor.get(), new ServerId(server), new WorldId(world)).stream().map(WorldView::of).toList();
    }

    @DELETE
    @Path("{world}")
    @Operation(operationId = "deleteWorld", summary = "Delete a world that is not in use",
            description = "Answers at once. The server is backed up before.")
    public JobView delete(@PathParam("id") UUID server, @PathParam("world") UUID world) {
        return JobView.of(worlds.delete(actor.get(), new ServerId(server), new WorldId(world)));
    }

    @Schema(name = "NewWorld", requiredProperties = {"name"})
    record Wish(String name, @Schema(description = "Random if left out") String seed) {
    }

    @Schema(name = "WorldName", requiredProperties = {"name"})
    record Name(@Schema(description = "Up to 40 characters") String name) {
    }

    @Schema(name = "World", requiredProperties = {"id", "picture", "inUse", "size"})
    record WorldView(UUID id, @Schema(description = "Left out for the first world until somebody names it") String name,
            Picture picture, boolean inUse, @Schema(description = "In bytes") long size,
            @Schema(description = "When it was open for the last time. Left out if it is still to be created")
            Instant lastPlayed) {

        private static WorldView of(World world) {
            return new WorldView(world.id().value(), world.name().orElse(null), world.picture(), world.inUse(),
                    world.size(), world.lastPlayed().orElse(null));
        }
    }
}
