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
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import chunkyard.adapter.rest.ModpacksResource.MissingView;
import chunkyard.core.account.Actor;
import chunkyard.core.mod.Friends;
import chunkyard.core.mod.ManageMods;
import chunkyard.core.mod.ManageMods.Found;
import chunkyard.core.mod.Mod;
import chunkyard.core.mod.ModCheck;
import chunkyard.core.mod.ModId;
import chunkyard.core.mod.ModList;
import chunkyard.core.mod.ModNow;
import chunkyard.core.mod.OpenPack;
import chunkyard.core.mod.Release;
import chunkyard.core.mod.Setback;
import chunkyard.core.mod.Source;
import chunkyard.core.server.ServerId;
import io.smallrye.common.annotation.RunOnVirtualThread;

/**
 * Every change counts from the next start of the server and answers with all mods as they are then. The server is backed
 * up right before, and goes back on its own if it does not start with the changes.
 */
@Path("/api/v1/servers/{id}/mods")
@RunOnVirtualThread
class ModsResource {

    private static final String WHEN = "Counts from the next start of the server.";

    private final ManageMods mods;
    private final OpenPack openPack;
    private final CurrentActor actor;

    ModsResource(ManageMods mods, OpenPack openPack, CurrentActor actor) {
        this.mods = mods;
        this.openPack = openPack;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "listMods", summary = "The mods or plugins of a server, by name")
    public ModsView list(@PathParam("id") UUID server) {
        return ModsView.of(mods.list(actor.get(), new ServerId(server)));
    }

    @GET
    @Path("pack")
    @Produces(JoinResource.PACK)
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = JoinResource.PACK, schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @Operation(operationId = "exportMods", summary = "All mods of a server as a modpack, for whoever wants to play the same",
            description = """
                    In the format of Modrinth, which most launchers understand. Other people can also make a server from it. It \
                    does not say where this server is, and leaves out what only its author may pass on. Only for servers whose \
                    mods somebody has chosen one by one.""")
    public Response export(@PathParam("id") UUID server) {
        Actor admin = actor.get();
        ServerId id = new ServerId(server);
        openPack.requireExport(admin, id);
        StreamingOutput pack = out -> openPack.export(admin, id, out);
        return Response.ok(pack, JoinResource.PACK).header(HttpHeaders.CONTENT_DISPOSITION, "attachment").build();
    }

    @GET
    @Path("search")
    @Operation(operationId = "searchMods", summary = "Find mods or plugins that fit a server, up to 20 at a time")
    public List<OfferView> search(@PathParam("id") UUID server,
            @QueryParam("source") @DefaultValue("MODRINTH") Source source,
            @Schema(description = "What to look for. Without it, you get what most people use")
            @QueryParam("words") @DefaultValue("") String words,
            @Schema(description = "How many you have seen already") @QueryParam("skip") @DefaultValue("0") int skip) {
        return mods.search(actor.get(), new ServerId(server), source, words, skip).stream().map(OfferView::of).toList();
    }

    @GET
    @Path("check")
    @Operation(operationId = "checkMod", summary = "What would happen if you added a mod, or got its update")
    public CheckView check(@PathParam("id") UUID server, @QueryParam("project") String project) {
        return CheckView.of(mods.check(actor.get(), new ServerId(server), text(project)));
    }

    @POST
    @Operation(operationId = "addMod", summary = "Add a mod with everything it needs", description = WHEN)
    public ModsView add(@PathParam("id") UUID server, Wish wish) {
        return ModsView.of(mods.add(actor.get(), new ServerId(server), text(wish.project())));
    }

    @POST
    @Path("upload")
    @Consumes("application/java-archive")
    @RequestBody(content = @Content(mediaType = "application/java-archive",
            schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @Operation(operationId = "uploadMod", summary = "Add a mod from a file", description = WHEN + """
             If it is another version of a mod that is there, it takes the place of that one.""")
    public ModsView upload(@PathParam("id") UUID server,
            @Schema(description = "Of the file, with .jar at the end") @QueryParam("name") String name, InputStream file) {
        return ModsView.of(mods.upload(actor.get(), new ServerId(server), text(name), file));
    }

    @POST
    @Path("by-hand")
    @Consumes("application/java-archive")
    @RequestBody(content = @Content(mediaType = "application/java-archive",
            schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @Operation(operationId = "bringMod", summary = "Bring a file that only you can download", description = """
            For a mod that you want to add or update. The check says which files that takes, and the answer says what is still \
            missing. The content of a file tells which one it is.""")
    public CheckView bring(@PathParam("id") UUID server, @QueryParam("project") String project, InputStream file) {
        return CheckView.of(mods.bring(actor.get(), new ServerId(server), text(project), file));
    }

    @POST
    @Path("update")
    @Operation(operationId = "updateMods", summary = "Update everything that has an update", description = WHEN + """
             What you have to download yourself stays as it is.""")
    public ModsView updateAll(@PathParam("id") UUID server) {
        return ModsView.of(mods.updateAll(actor.get(), new ServerId(server)));
    }

    @POST
    @Path("software/update")
    @Operation(operationId = "updateModSoftware", summary = "Update the software that loads the mods", description = WHEN + """
             This also happens on its own whenever you add or update a mod.""")
    public ModsView updateSoftware(@PathParam("id") UUID server) {
        return ModsView.of(mods.updateSoftware(actor.get(), new ServerId(server)));
    }

    @POST
    @Path("{mod}/update")
    @Operation(operationId = "updateMod", summary = "Update a mod", description = WHEN)
    public ModsView update(@PathParam("id") UUID server, @PathParam("mod") UUID mod) {
        return ModsView.of(mods.update(actor.get(), new ServerId(server), new ModId(mod)));
    }

    @GET
    @Path("{mod}/news")
    @Operation(operationId = "getModNews", summary = "What is new in the update of a mod")
    public NewsView news(@PathParam("id") UUID server, @PathParam("mod") UUID mod) {
        return new NewsView(mods.news(actor.get(), new ServerId(server), new ModId(mod)));
    }

    @PUT
    @Path("{mod}/on")
    @Operation(operationId = "turnMod", summary = "Turn a mod off without deleting it, or on again", description = WHEN)
    public ModsView turn(@PathParam("id") UUID server, @PathParam("mod") UUID mod, Turn turn) {
        return ModsView.of(mods.turn(actor.get(), new ServerId(server), new ModId(mod), Boolean.TRUE.equals(turn.on())));
    }

    @DELETE
    @Path("{mod}")
    @Operation(operationId = "removeMod", summary = "Remove a mod, and what only this one needed", description = WHEN)
    public ModsView remove(@PathParam("id") UUID server, @PathParam("mod") UUID mod) {
        return ModsView.of(mods.remove(actor.get(), new ServerId(server), new ModId(mod)));
    }

    @DELETE
    @Path("{mod}/change")
    @Operation(operationId = "leaveMod", summary = "Leave a mod as it is, whatever was planned for the next start")
    public ModsView leave(@PathParam("id") UUID server, @PathParam("mod") UUID mod) {
        return ModsView.of(mods.leave(actor.get(), new ServerId(server), new ModId(mod)));
    }

    @DELETE
    @Path("changes")
    @Operation(operationId = "leaveMods", summary = "Leave all mods as they are, whatever was planned for the next start")
    public ModsView leaveAll(@PathParam("id") UUID server) {
        return ModsView.of(mods.leaveAll(actor.get(), new ServerId(server)));
    }

    @POST
    @Path("changes/retry")
    @Operation(operationId = "retryModChanges",
            summary = "Try the same changes again with the next start, after the server did not start with them")
    public ModsView tryAgain(@PathParam("id") UUID server) {
        return ModsView.of(mods.tryAgain(actor.get(), new ServerId(server)));
    }

    private static String text(String text) {
        return text == null ? "" : text;
    }

    @Schema(name = "NewMod", requiredProperties = {"project"})
    record Wish(@Schema(description = "As the search names it") String project) {
    }

    @Schema(name = "ModTurn", requiredProperties = {"on"})
    record Turn(Boolean on) {
    }

    @Schema(name = "Mods", requiredProperties = {"mods", "waiting", "stopped", "notLoaded"})
    record ModsView(List<ModView> mods,
            @Schema(description = """
                    The build of the software that loads the mods. Left out until the server has started for the first \
                    time""") String build,
            @Schema(description = "A newer build of the same") NewBuildView newBuild,
            @Schema(description = "Whether anything changes with the next start") boolean waiting,
            @Schema(description = """
                    Whether that waits until you say that it should be tried again, because the server did not start with \
                    it""") boolean stopped,
            @Schema(description = "Why the last changes did not work out") SetbackView setback,
            @Schema(description = "What the running server goes on without, because it is broken or misses something")
            List<NotLoadedView> notLoaded,
            @Schema(description = """
                    How much memory would suit the server with all of these, in megabytes. Left out if it has \
                    enough""") Integer moreMemory,
            @Schema(description = "When Chunkyard looked for updates for the last time") Instant lookedAt) {

        private static ModsView of(ModList list) {
            return new ModsView(list.mods().stream().map(ModView::of).toList(), list.build().orElse(null),
                    list.newBuild().map(build -> new NewBuildView(build.name(), build.waiting())).orElse(null),
                    list.waiting(), list.stopped(), list.setback().map(SetbackView::of).orElse(null),
                    list.notLoaded().entrySet().stream()
                            .map(one -> new NotLoadedView(one.getKey(), one.getValue())).toList(),
                    list.moreMemory().isPresent() ? list.moreMemory().getAsInt() : null, list.lookedAt().orElse(null));
        }
    }

    @Schema(name = "NotLoaded", requiredProperties = {"name", "reason"})
    record NotLoadedView(@Schema(description = "Of the plugin or its file") String name,
            @Schema(description = "In the words of the server. Empty if it did not say") String reason) {
    }

    @Schema(name = "NewBuild", requiredProperties = {"name", "waiting"})
    record NewBuildView(String name, @Schema(description = "Whether the server gets it with the next start") boolean waiting) {
    }

    @Schema(name = "ModSetback", requiredProperties = {"problem", "takenBack", "said"})
    record SetbackView(ApiError problem,
            @Schema(description = "Whether the server went back to what it had before") boolean takenBack,
            @Schema(description = "What the server itself said about it") List<String> said) {

        static SetbackView of(Setback setback) {
            return new SetbackView(ApiError.of(setback.problem()), setback.takenBack(), setback.said());
        }
    }

    @Schema(name = "Mod", requiredProperties = {"id", "file", "name", "number", "friends", "on", "outdated", "packed",
            "neededBy"})
    record ModView(@Schema(description = "Another one after an update") UUID id, String file, String name,
            @Schema(description = "Its version. Empty if nobody knows") String number, Friends friends, boolean on,
            @Schema(description = """
                    Whether it was turned off because it has no version for this Minecraft yet. Its next update turns it on \
                    again""") boolean outdated,
            @Schema(description = "Whether it belongs to the modpack of the server, and changes together with it")
            boolean packed,
            @Schema(description = "Left out if the catalog does not know this file") String project,
            @Schema(description = "Where you can read about it") String page,
            @Schema(description = "What happens to it with the next start") ModNow.Waiting waiting,
            @Schema(description = "The version it gets then, if it is updated") String next,
            @Schema(description = "A newer version that nobody has asked for yet") UpdateView update,
            @Schema(description = "The names of others that do not work without it") List<String> neededBy) {

        private static ModView of(ModNow now) {
            Mod mod = now.mod();
            return new ModView(now.id().value(), mod.file(), mod.name(), mod.number(), now.friends(), mod.on(),
                    mod.outdated(), mod.packed(),
                    mod.release().map(Release::project).orElse(null),
                    mod.release().map(Release::page).filter(page -> !page.isEmpty()).orElse(null),
                    now.waiting().orElse(null), now.next().orElse(null), now.update().map(UpdateView::of).orElse(null),
                    now.neededBy());
        }
    }

    @Schema(name = "ModUpdate", requiredProperties = {"number", "published", "byHand"})
    record UpdateView(String number, Instant published,
            @Schema(description = "Whether you have to download it yourself, because its author wants that") boolean byHand) {

        private static UpdateView of(Release release) {
            return new UpdateView(release.number(), release.published(), release.isByHand());
        }
    }

    @Schema(name = "ModOffer", requiredProperties = {"project", "name", "text", "downloads", "page", "there"})
    record OfferView(String project, String name, String text,
            @Schema(description = "Left out if nobody knows before you add it") Friends friends, long downloads,
            @Schema(description = "Where you can read about it") String page,
            @Schema(description = "Whether the server has it, or gets it with the next start") boolean there) {

        private static OfferView of(Found found) {
            return new OfferView(found.offer().project(), found.offer().name(), found.offer().text(),
                    found.offer().friends().orElse(null), found.offer().downloads(), found.offer().page(), found.there());
        }
    }

    @Schema(name = "ModCheck", requiredProperties = {"name", "friends", "brings", "conflicts", "byHand"})
    record CheckView(String name, Friends friends,
            @Schema(description = "The names of others that come along because it needs them") List<String> brings,
            @Schema(description = "The names of those that it does not work together with") List<String> conflicts,
            @Schema(description = "What you have to download yourself first") List<MissingView> byHand) {

        private static CheckView of(ModCheck check) {
            return new CheckView(check.name(), check.friends(), check.brings(), check.conflicts(),
                    check.byHand().stream().map(one -> new MissingView(one.file(), one.page())).toList());
        }
    }

    @Schema(name = "ModNews", requiredProperties = {"text"})
    record NewsView(@Schema(description = "In Markdown. Empty if its makers do not say") String text) {
    }
}
