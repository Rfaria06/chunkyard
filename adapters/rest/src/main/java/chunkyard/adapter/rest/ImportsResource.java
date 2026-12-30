package chunkyard.adapter.rest;

import java.io.InputStream;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import io.smallrye.common.annotation.RunOnVirtualThread;

import chunkyard.adapter.rest.ServersResource.KindView;
import chunkyard.core.arrival.FoundServer;
import chunkyard.core.arrival.ImportServer;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;

/** Zips that people want to make a server from. The server itself is then made with {@code createServer}. */
@Path("/api/v1/imports")
class ImportsResource {

    private final ImportServer imports;
    private final CurrentActor actor;

    ImportsResource(ImportServer imports, CurrentActor actor) {
        this.imports = imports;
        this.actor = actor;
    }

    @POST
    @Consumes("application/zip")
    @RunOnVirtualThread
    @RequestBody(content = @Content(mediaType = "application/zip",
            schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @Operation(operationId = "uploadServer", summary = "Upload a zip to make a server from",
            description = """
                    The zip can have the folder of a server in it, whatever ran it before, or only a world. Says what it is. To \
                    make a server from it, name its id when you create one. It waits for that for a day.""")
    public FoundView upload(@Schema(description = "What the file is called") @QueryParam("name") @DefaultValue("") String name,
            InputStream zip) {
        return FoundView.of(imports.look(actor.get(), name, zip));
    }

    @DELETE
    @Path("{id}")
    @APIResponse(responseCode = "204", description = "Gone")
    @Operation(operationId = "discardUpload", summary = "Delete an uploaded zip that no server was made from")
    public void discard(@PathParam("id") UUID id) {
        imports.discard(actor.get(), new ServerId(id));
    }

    @Schema(name = "FoundServer", requiredProperties = {"id", "name", "onlyWorld", "lacksMods", "kind", "kinds", "worlds", "mods",
            "size", "suggestedMemory", "minMemory", "maxMemory"})
    record FoundView(UUID id, @Schema(description = "What the server, its world or the file is called") String name,
            @Schema(description = "Whether there is only a world in it") boolean onlyWorld,
            @Schema(description = "Whether the world was played with mods that are not in the zip") boolean lacksMods,
            @Schema(description = "What the server was made of, or what fits the world") ServerKind kind,
            @Schema(description = "The versions of Minecraft that can open it") List<KindView> kinds,
            @Schema(description = "The version that has played it last, if anything in there says it") String played,
            int worlds, @Schema(description = "How many mods or plugins") int mods,
            @Schema(description = "In bytes") long size,
            @Schema(description = "In megabytes, like the other two") int suggestedMemory, int minMemory, int maxMemory) {

        private static FoundView of(FoundServer found) {
            return new FoundView(found.id().value(), found.name(), found.onlyWorld(), found.lacksMods(), found.kind(),
                    found.versions().entrySet().stream().map(kind -> new KindView(kind.getKey(), kind.getValue(), List.of())).toList(),
                    found.played().orElse(null), found.worlds(), found.mods(), found.size(), found.usual(),
                    found.memory().min(), found.memory().max());
        }
    }
}
