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

import chunkyard.core.account.Actor;
import chunkyard.core.backup.Backup;
import chunkyard.core.backup.BackupId;
import chunkyard.core.backup.ManageBackups;
import chunkyard.core.server.ServerId;
import io.smallrye.common.annotation.RunOnVirtualThread;

@Path("/api/v1/servers/{id}/backups")
class BackupsResource {

    private final ManageBackups backups;
    private final CurrentActor actor;

    BackupsResource(ManageBackups backups, CurrentActor actor) {
        this.backups = backups;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "listBackups", summary = "Every backup of a server, newest first")
    public List<BackupView> list(@PathParam("id") UUID server) {
        return backups.list(actor.get(), new ServerId(server)).stream().map(BackupView::of).toList();
    }

    @POST
    @Operation(operationId = "backUp", summary = "Back up a server",
            description = "Answers at once. The server stays online, and the backup is there when the job has ended.")
    public JobView backUp(@PathParam("id") UUID server) {
        return JobView.of(backups.backUp(actor.get(), new ServerId(server)));
    }

    @POST
    @Path("{backup}/restore")
    @Operation(operationId = "goBack", summary = "Take a server back to a backup",
            description = """
                    Answers at once. The server stops for it and starts again afterwards. Its current state is backed up \
                    before, so that you can undo this the same way. Who may join stays as it is.""")
    public JobView goBack(@PathParam("id") UUID server, @PathParam("backup") UUID backup) {
        return JobView.of(backups.goBack(actor.get(), new ServerId(server), new BackupId(backup)));
    }

    @PUT
    @Path("{backup}/name")
    @Operation(operationId = "nameBackup", summary = "Give a backup a name, or take it away",
            description = "A backup with a name is kept until you delete it.")
    public BackupView rename(@PathParam("id") UUID server, @PathParam("backup") UUID backup, Name name) {
        return BackupView.of(backups.rename(actor.get(), new ServerId(server), new BackupId(backup),
                Optional.ofNullable(name.name())));
    }

    @DELETE
    @Path("{backup}")
    @APIResponse(responseCode = "204", description = "Deleted")
    @Operation(operationId = "deleteBackup", summary = "Delete a backup")
    public void delete(@PathParam("id") UUID server, @PathParam("backup") UUID backup) {
        backups.delete(actor.get(), new ServerId(server), new BackupId(backup));
    }

    /** What goes wrong after the first byte can only be told by breaking off, so the rest is checked before. */
    @GET
    @Path("{backup}/download")
    @Produces("application/zip")
    @RunOnVirtualThread
    @APIResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/zip",
            schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @Operation(operationId = "downloadBackup", summary = "A backup as a zip that works without Chunkyard")
    public Response download(@PathParam("id") UUID server, @PathParam("backup") UUID backup) {
        Actor who = actor.get();
        Backup wanted = backups.one(who, new ServerId(server), new BackupId(backup));
        StreamingOutput zip = out -> backups.download(who, wanted.server(), wanted.id(), out);
        return Response.ok(zip, new MediaType("application", "zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment")
                .build();
    }

    @Schema(name = "BackupName")
    record Name(@Schema(description = "Up to 60 characters, or nothing to take the name away") String name) {
    }

    @Schema(name = "Backup", requiredProperties = {"id", "at", "reason", "world", "playing", "size", "damaged", "version"})
    record BackupView(UUID id, Instant at, Backup.Reason reason,
            @Schema(description = "The world that was in use") UUID world,
            @Schema(description = "What it was called. Left out for a first world without a name") String worldName,
            @Schema(description = "How many people were playing") int playing,
            @Schema(description = "Who asked for it, or who went back to another backup right after") String madeBy,
            @Schema(description = "Which moment the server went back to right after") Instant wentTo,
            @Schema(description = "A backup with a name is kept until you delete it") String name,
            @Schema(description = "In bytes") long size,
            @Schema(description = "Some of its files are broken, so nobody can go back to it") boolean damaged,
            @Schema(description = "The version of Minecraft that the server had, and gets again") String version,
            @Schema(description = "The version of its modpack that the server had, if it had one") String modpack) {

        private static BackupView of(Backup backup) {
            return new BackupView(backup.id().value(), backup.at(), backup.reason(), backup.world().id().value(),
                    backup.world().name().orElse(null), backup.playing(),
                    backup.madeBy().orElse(null), backup.wentTo().orElse(null), backup.name().orElse(null),
                    backup.size(), backup.damaged(), backup.then().version(), backup.then().modpack().orElse(null));
        }
    }
}
