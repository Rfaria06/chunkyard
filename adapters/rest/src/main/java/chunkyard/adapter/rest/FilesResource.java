package chunkyard.adapter.rest;

import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import chunkyard.core.account.Actor;
import chunkyard.core.file.Entry;
import chunkyard.core.file.ManageFiles;
import chunkyard.core.file.Mistake;
import chunkyard.core.file.TextFile;
import chunkyard.core.server.ServerId;
import io.smallrye.common.annotation.RunOnVirtualThread;

/** For the settings that Chunkyard does not know. The programs of a server are not in here. */
@Path("/api/v1/servers/{id}/files")
@RunOnVirtualThread
class FilesResource {

    private static final String PATH = "From the server's folder, with a slash between folders";

    private final ManageFiles files;
    private final CurrentActor actor;

    FilesResource(ManageFiles files, CurrentActor actor) {
        this.files = files;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "listFiles", summary = "What is in a folder of a server")
    public List<EntryView> list(@PathParam("id") UUID server,
            @Schema(description = PATH + ". The server's folder itself if this is left out")
            @QueryParam("folder") @DefaultValue("") String folder) {
        return files.list(actor.get(), new ServerId(server), folder).stream().map(EntryView::of).toList();
    }

    @GET
    @Path("text")
    @Operation(operationId = "openFile", summary = "The text in a file")
    public TextView open(@PathParam("id") UUID server,
            @Schema(description = PATH) @QueryParam("path") @DefaultValue("") String path) {
        return TextView.of(files.open(actor.get(), new ServerId(server), path));
    }

    @PUT
    @Path("text")
    @Operation(operationId = "saveFile", summary = "Change the text in a file",
            description = """
                    What was in it before is kept. Nothing is saved if the server could not read the new text anymore. Most \
                    changes only count after a restart.""")
    public SavedView save(@PathParam("id") UUID server,
            @Schema(description = PATH) @QueryParam("path") @DefaultValue("") String path, NewText text) {
        Mistake mistake = files.save(actor.get(), new ServerId(server), path, text.text() == null ? "" : text.text(),
                text.state() == null ? "" : text.state(), Boolean.TRUE.equals(text.anyway())).orElse(null);
        return new SavedView(mistake == null,
                mistake == null ? null : new MistakeView(mistake.line(), mistake.what()));
    }

    @GET
    @Path("earlier")
    @Operation(operationId = "openEarlierFile", summary = "What was in a file before somebody changed it")
    public EarlierView earlier(@PathParam("id") UUID server,
            @Schema(description = PATH) @QueryParam("path") @DefaultValue("") String path,
            @Schema(description = "When it was changed") @QueryParam("changed") Instant changed) {
        return new EarlierView(files.earlier(actor.get(), new ServerId(server), path,
                changed == null ? Instant.EPOCH : changed));
    }

    @POST
    @Path("upload")
    @Consumes(MediaType.APPLICATION_OCTET_STREAM)
    @RequestBody(content = @Content(mediaType = MediaType.APPLICATION_OCTET_STREAM,
            schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @APIResponse(responseCode = "204", description = "Uploaded")
    @Operation(operationId = "uploadFile", summary = "Put a file into a folder of a server",
            description = "It takes the place of a file with the same name.")
    public void upload(@PathParam("id") UUID server,
            @Schema(description = PATH) @QueryParam("folder") @DefaultValue("") String folder,
            @QueryParam("name") @DefaultValue("") String name, InputStream content) {
        files.upload(actor.get(), new ServerId(server), folder, name, content);
    }

    @GET
    @Path("download")
    @Produces(MediaType.APPLICATION_OCTET_STREAM)
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = MediaType.APPLICATION_OCTET_STREAM,
                    schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @Operation(operationId = "downloadFile", summary = "A file as it is")
    public Response download(@PathParam("id") UUID server,
            @Schema(description = PATH) @QueryParam("path") @DefaultValue("") String path) {
        Actor who = actor.get();
        ServerId id = new ServerId(server);
        files.requireThere(who, id, path);
        StreamingOutput content = out -> files.download(who, id, path, out);
        return Response.ok(content, MediaType.APPLICATION_OCTET_STREAM_TYPE)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment")
                .build();
    }

    @DELETE
    @APIResponse(responseCode = "204", description = "Deleted")
    @Operation(operationId = "deleteFile", summary = "Delete a file",
            description = "Many mods and plugins then write it anew with their next start.")
    public void delete(@PathParam("id") UUID server,
            @Schema(description = PATH) @QueryParam("path") @DefaultValue("") String path) {
        files.delete(actor.get(), new ServerId(server), path);
    }

    @Schema(name = "FileEntry", requiredProperties = {"path", "kind", "files", "size", "modified"})
    record EntryView(@Schema(description = PATH) String path, Entry.Kind kind,
            @Schema(description = "How many are in it, for a folder") int files,
            @Schema(description = "In bytes") long size, Instant modified) {

        private static EntryView of(Entry entry) {
            return new EntryView(entry.path(), entry.kind(), entry.files(), entry.size(), entry.modified());
        }
    }

    @Schema(name = "TextFile", requiredProperties = {"path", "text", "state", "readOnly", "cut", "earlier"})
    record TextView(String path, String text,
            @Schema(description = "Send it along when you save the file, so that nobody else's change is lost") String state,
            boolean readOnly, @Schema(description = "Whether the beginning is missing, as it is too long") boolean cut,
            @Schema(description = "When it was changed here, newest first") List<Instant> earlier) {

        private static TextView of(TextFile file) {
            return new TextView(file.path(), file.text(), file.state(), file.readOnly(), file.cut(), file.earlier());
        }
    }

    @Schema(name = "NewText", requiredProperties = {"text", "state"})
    record NewText(String text, @Schema(description = "As you got it when you opened the file") String state,
            @Schema(description = "Whether to save it although it has a mistake") Boolean anyway) {
    }

    @Schema(name = "SavedFile", requiredProperties = {"saved"})
    record SavedView(boolean saved, @Schema(description = "Why it was not saved") MistakeView mistake) {
    }

    @Schema(name = "FileMistake", requiredProperties = {"line", "what"})
    record MistakeView(@Schema(description = "Counts from 1") int line, String what) {
    }

    @Schema(name = "EarlierText", requiredProperties = {"text"})
    record EarlierView(String text) {
    }
}
