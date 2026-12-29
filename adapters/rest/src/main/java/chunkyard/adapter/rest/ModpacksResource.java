package chunkyard.adapter.rest;

import java.util.List;

import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import chunkyard.core.mod.ManageModpacks;
import chunkyard.core.mod.ModpackContent.Item;
import chunkyard.core.mod.ModpackDetails;
import chunkyard.core.mod.ModpackFound;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.Topic;
import chunkyard.core.server.ServerKind;
import io.smallrye.common.annotation.RunOnVirtualThread;

/** Ready-made modpacks to make a server from. */
@Path("/api/v1/catalog/modpacks")
@RunOnVirtualThread
class ModpacksResource {

    private final ManageModpacks modpacks;
    private final CurrentActor actor;

    ModpacksResource(ManageModpacks modpacks, CurrentActor actor) {
        this.modpacks = modpacks;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "searchModpacks", summary = "Find modpacks that a server can have, up to 20 at a time")
    public List<OfferView> search(@QueryParam("source") @DefaultValue("MODRINTH") Source source,
            @QueryParam("topic") @DefaultValue("ALL") Topic topic,
            @Schema(description = "What to look for. Without it, you get what most people use")
            @QueryParam("words") @DefaultValue("") String words,
            @Schema(description = "How many you have seen already") @QueryParam("skip") @DefaultValue("0") int skip) {
        return modpacks.search(actor.get(), source, topic, words, skip).stream().map(OfferView::of).toList();
    }

    @GET
    @Path("{source}/{project}")
    @Operation(operationId = "getModpack", summary = "What a new server with the newest version of a modpack would be")
    public DetailsView look(@PathParam("source") Source source, @PathParam("project") String project) {
        return DetailsView.of(modpacks.look(actor.get(), source, project));
    }

    @GET
    @Path("{source}/{project}/picture")
    @APIResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "image/*",
            schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @Operation(operationId = "getModpackPicture", summary = "The picture of a modpack")
    public Response picture(@PathParam("source") Source source, @PathParam("project") String project) {
        return CatalogResource.show(modpacks.picture(actor.get(), source, project).orElseThrow(NotFoundException::new));
    }

    @Schema(name = "ModpackOffer", requiredProperties = {"source", "project", "name", "text", "downloads", "page"})
    record OfferView(Source source, String project, String name, String text,
            @Schema(description = "The version of the game that its newest version is for") String minecraft,
            @Schema(description = "How many mods it has. Left out if nobody knows before you look closer") Integer mods,
            @Schema(description = "How much a server should have for it, in megabytes. Left out as well then") Integer memory,
            @Schema(description = "Whether this computer has that much to spare") ModpackFound.Fit fit, long downloads,
            @Schema(description = "Where you can read about it") String page) {

        private static OfferView of(ModpackFound found) {
            return new OfferView(found.offer().source(), found.offer().project(), found.offer().name(), found.offer().text(),
                    found.offer().minecraft().orElse(null),
                    found.offer().mods().isPresent() ? found.offer().mods().getAsInt() : null,
                    found.memory().isPresent() ? found.memory().getAsInt() : null, found.fit().orElse(null),
                    found.offer().downloads(), found.offer().page());
        }
    }

    @Schema(name = "Modpack", requiredProperties = {"source", "project", "name", "number", "minecraft", "kind", "mods", "memory",
            "fit", "page", "missing"})
    record DetailsView(Source source, String project, String name,
            @Schema(description = "What its makers call this version") String number, String minecraft, ServerKind kind,
            @Schema(description = "How many it has, also for the game of a player") int mods,
            @Schema(description = "How much the server gets if you do not choose, in megabytes") int memory,
            @Schema(description = "Whether this computer has that much to spare") ModpackFound.Fit fit, String page,
            @Schema(description = "What you have to download yourself before the server can start") List<MissingView> missing) {

        private static DetailsView of(ModpackDetails details) {
            return new DetailsView(details.release().source(), details.release().project(), details.content().name(),
                    details.content().number(), details.content().minecraft(), details.content().kind(), details.mods(),
                    details.memory(), details.fit(), details.release().page(),
                    details.missing().stream().map(MissingView::of).toList());
        }
    }

    @Schema(name = "MissingFile", requiredProperties = {"file", "page"})
    record MissingView(String file, @Schema(description = "Where you can download it") String page) {

        static MissingView of(Item item) {
            return new MissingView(item.path().substring(item.path().lastIndexOf('/') + 1), item.page());
        }
    }
}
