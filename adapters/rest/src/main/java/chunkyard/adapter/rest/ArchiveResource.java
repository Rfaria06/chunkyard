package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import io.smallrye.common.annotation.RunOnVirtualThread;

import chunkyard.core.account.Actor;
import chunkyard.core.backup.ArchivedServer;
import chunkyard.core.backup.Backup;
import chunkyard.core.backup.ManageArchive;
import chunkyard.core.server.Picture;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;

/** The servers that nobody plays on for now. A server gets here with {@code archiveServer}. */
@Path("/api/v1/archive")
class ArchiveResource {

    private final ManageArchive archive;
    private final CurrentActor actor;

    ArchiveResource(ManageArchive archive, CurrentActor actor) {
        this.archive = archive;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "listArchive", summary = "Every server in the archive, the last one first",
            description = "Also has the servers that Chunkyard only finds in the backups, because its database is another one.")
    public List<ArchivedView> list() {
        return archive.list(actor.get()).stream().map(ArchivedView::of).toList();
    }

    @POST
    @Path("{id}/bring-back")
    @Operation(operationId = "bringServerBack", summary = "Take a server out of the archive",
            description = "Answers at once. When the job has ended, the server is there again and off.")
    public JobView bringBack(@PathParam("id") UUID id, Wish wish) {
        return JobView.of(archive.bringBack(actor.get(), new ServerId(id), Boolean.TRUE.equals(wish.licenceAccepted())));
    }

    @DELETE
    @Path("{id}")
    @Operation(operationId = "deleteArchivedServer", summary = "Delete a server in the archive with all of its backups",
            description = "Answers at once. Nobody can bring it back afterwards.")
    public JobView delete(@PathParam("id") UUID id) {
        return JobView.of(archive.delete(actor.get(), new ServerId(id)));
    }

    /** What goes wrong after the first byte can only be told by breaking off, so the rest is checked before. */
    @GET
    @Path("{id}/download")
    @Produces("application/zip")
    @RunOnVirtualThread
    @APIResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/zip",
            schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @Operation(operationId = "downloadArchivedServer", summary = "A server in the archive as a zip that works without Chunkyard")
    public Response download(@PathParam("id") UUID id) {
        Actor who = actor.get();
        ArchivedServer wanted = archive.one(who, new ServerId(id));
        StreamingOutput zip = out -> archive.download(who, wanted.server().id(), out);
        return Response.ok(zip, new MediaType("application", "zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment")
                .build();
    }

    @Schema(name = "BringBack")
    record Wish(@Schema(description = """
            Whether you accept the Minecraft licence terms, https://www.minecraft.net/en-us/eula. Only needed for a server that \
            Chunkyard has found in the backups""") Boolean licenceAccepted) {
    }

    @Schema(name = "ArchivedServer", requiredProperties = {"id", "name", "picture", "kind", "version", "at", "found"})
    record ArchivedView(UUID id, String name, Picture picture, ServerKind kind, String version,
            @Schema(description = "When it was archived, or when its last backup was made if it was found") Instant at,
            @Schema(description = "Who archived it") String by,
            @Schema(description = "How large its last backup is, in bytes. Left out if nobody can read one") Long size,
            @Schema(description = "Whether Chunkyard only knows it from the backups") boolean found) {

        private static ArchivedView of(ArchivedServer archived) {
            return new ArchivedView(archived.server().id().value(), archived.server().name(), archived.server().picture(),
                    archived.server().kind(), archived.server().version(), archived.at(), archived.by().orElse(null),
                    archived.backup().map(Backup::size).orElse(null), archived.found());
        }
    }
}
