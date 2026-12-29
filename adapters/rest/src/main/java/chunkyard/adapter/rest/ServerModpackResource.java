package chunkyard.adapter.rest;

import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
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

import chunkyard.adapter.rest.ModpacksResource.MissingView;
import chunkyard.adapter.rest.UpgradesResource.FitView;
import chunkyard.adapter.rest.UpgradesResource.UpgradeSetbackView;
import chunkyard.core.mod.ManageModpacks;
import chunkyard.core.mod.ModpackCheck;
import chunkyard.core.mod.ModpackNow;
import chunkyard.core.mod.ModpackRelease;
import chunkyard.core.mod.Source;
import chunkyard.core.server.ServerId;
import io.smallrye.common.annotation.RunOnVirtualThread;

/** The modpack that a server is made from. It decides about Minecraft and most mods, so it is updated as one piece. */
@Path("/api/v1/servers/{id}/modpack")
@RunOnVirtualThread
class ServerModpackResource {

    private final ManageModpacks modpacks;
    private final CurrentActor actor;
    private final Addresses addresses;

    ServerModpackResource(ManageModpacks modpacks, CurrentActor actor, Addresses addresses) {
        this.modpacks = modpacks;
        this.actor = actor;
        this.addresses = addresses;
    }

    @GET
    @Operation(operationId = "getServerModpack", summary = "The modpack of a server",
            description = "There is nothing here if somebody has chosen the mods of the server one by one.")
    public NowView get(@PathParam("id") UUID server) {
        return NowView.of(modpacks.now(actor.get(), new ServerId(server)).orElseThrow(NotFoundException::new));
    }

    @POST
    @Path("files")
    @Consumes("application/octet-stream")
    @RequestBody(content = @Content(mediaType = "application/octet-stream",
            schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @Operation(operationId = "bringModpackFile", summary = "Bring a file that the modpack needs and only you can download",
            description = "Its content tells which one it is, so its name does not matter.")
    public NowView bring(@PathParam("id") UUID server, @QueryParam("name") String name, InputStream file) {
        return NowView.of(modpacks.bring(actor.get(), new ServerId(server), name, file));
    }

    @GET
    @Path("update")
    @Operation(operationId = "checkModpackUpdate", summary = "What the update to the newest version would change")
    public CheckView check(@PathParam("id") UUID server) {
        return CheckView.of(modpacks.check(actor.get(), new ServerId(server)));
    }

    @GET
    @Path("update/news")
    @Operation(operationId = "getModpackNews", summary = "What is new in the newest version")
    public ModsResource.NewsView news(@PathParam("id") UUID server) {
        return new ModsResource.NewsView(modpacks.news(actor.get(), new ServerId(server)));
    }

    @POST
    @Path("update")
    @Operation(operationId = "updateModpack", summary = "Update a server to the newest version of its modpack",
            description = """
                    Answers at once. Whoever is playing gets a warning. Then the server is backed up, gets everything it needs \
                    and starts. If it does not start, it goes back on its own.""")
    public ServerView update(@PathParam("id") UUID server) {
        return ServerView.of(modpacks.update(actor.get(), new ServerId(server)), addresses);
    }

    @POST
    @Path("update/undo")
    @Operation(operationId = "undoModpackUpdate",
            summary = "Take a server back to the moment right before the last update of its modpack",
            description = "Answers at once. The current state is backed up before, so that you can come back to it.")
    public JobView undo(@PathParam("id") UUID server) {
        return JobView.of(modpacks.undo(actor.get(), new ServerId(server)));
    }

    @PUT
    @Path("update/reminder")
    @Operation(operationId = "remindOfModpackUpdate", summary = "Choose whether Chunkyard tells you about the newest version")
    public NowView remind(@PathParam("id") UUID server, Reminder reminder) {
        return NowView.of(modpacks.remind(actor.get(), new ServerId(server), Boolean.TRUE.equals(reminder.on())));
    }

    @Schema(name = "ModpackReminder", requiredProperties = {"on"})
    record Reminder(Boolean on) {
    }

    @Schema(name = "ServerModpack", requiredProperties = {"source", "project", "name", "number", "page", "installed", "mods",
            "leftOut", "missing", "reminder"})
    record NowView(Source source, String project, String name,
            @Schema(description = "What its makers call the version that the server has") String number,
            @Schema(description = "Where you can read about that version") String page,
            @Schema(description = "Whether the server has it. Otherwise it gets it with its first start") boolean installed,
            @Schema(description = "How many of its mods the server loads") int mods,
            @Schema(description = """
                    The names of the mods that the server goes without, because they only do something in the game of a \
                    player""") List<String> leftOut,
            @Schema(description = "What you have to download yourself before the server can have it") List<MissingView> missing,
            @Schema(description = "A newer version that nobody has asked for yet") NewerView newer,
            @Schema(description = "Whether Chunkyard tells you about that one") boolean reminder,
            @Schema(description = "The last update, as long as you can undo it") DoneView last,
            @Schema(description = "Why the last update did not work out") UpgradeSetbackView setback) {

        private static NowView of(ModpackNow now) {
            return new NowView(now.source(), now.project(), now.name(), now.number(), now.page(), now.installed(), now.mods(),
                    now.leftOut(), now.missing().stream().map(MissingView::of).toList(),
                    now.newer().map(NewerView::of).orElse(null), now.reminder(), now.last().map(DoneView::of).orElse(null),
                    now.setback().map(UpgradeSetbackView::of).orElse(null));
        }
    }

    @Schema(name = "NewerModpack", requiredProperties = {"number", "minecraft", "page"})
    record NewerView(String number, String minecraft, String page) {

        private static NewerView of(ModpackRelease release) {
            return new NewerView(release.number(), release.minecraft(), release.page());
        }
    }

    @Schema(name = "LastModpackUpdate", requiredProperties = {"from", "at", "playedMinutes"})
    record DoneView(@Schema(description = "The version before") String from, Instant at, String by,
            @Schema(description = "How long somebody has played since then") long playedMinutes) {

        private static DoneView of(ModpackNow.Done done) {
            return new DoneView(done.from(), done.at(), done.by().orElse(null), done.played().toMinutes());
        }
    }

    @Schema(name = "ModpackCheck", requiredProperties = {"number", "minecraft", "java", "mods", "missing", "enoughRoom", "free",
            "needed"})
    record CheckView(String number, String minecraft, @Schema(description = "The Java it would run on") int java,
            @Schema(description = """
                    How it looks for the mods that somebody has added to the modpack. Empty if nothing changes for them. The \
                    ones that cannot come along are turned off""") List<FitView> mods,
            @Schema(description = "What you have to download yourself first") List<MissingView> missing, boolean enoughRoom,
            @Schema(description = "Room on the disk, in bytes") long free,
            @Schema(description = "How much of it the update needs at most, with the backup before it") long needed) {

        private static CheckView of(ModpackCheck check) {
            return new CheckView(check.content().number(), check.content().minecraft(), check.java(),
                    check.mods().stream().map(FitView::of).toList(), check.missing().stream().map(MissingView::of).toList(),
                    check.hasRoom(), check.free(), check.needed());
        }
    }
}
