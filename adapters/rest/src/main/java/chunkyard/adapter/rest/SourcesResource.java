package chunkyard.adapter.rest;

import java.util.List;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.mod.ManageSources;
import chunkyard.core.mod.ManageSources.SourceNow;
import chunkyard.core.mod.Source;
import io.smallrye.common.annotation.RunOnVirtualThread;

/** The places where mods and modpacks come from. Some only answer to somebody with a key. */
@Path("/api/v1/mod-sources")
@RunOnVirtualThread
class SourcesResource {

    private final ManageSources sources;
    private final CurrentActor actor;

    SourcesResource(ManageSources sources, CurrentActor actor) {
        this.sources = sources;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "listModSources", summary = "The places where mods and modpacks can come from")
    public List<SourceView> list() {
        return sources.all(actor.get()).stream().map(SourceView::of).toList();
    }

    @PUT
    @Path("{source}/key")
    @Operation(operationId = "connectModSource", summary = "Connect such a place with your own key",
            description = "The key is tried out first. It is stored encrypted, and no answer ever contains it.")
    public SourceView connect(@PathParam("source") Source source, NewKey key) {
        return SourceView.of(sources.connect(actor.get(), source, key.key() == null ? "" : key.key()));
    }

    @DELETE
    @Path("{source}/key")
    @Operation(operationId = "disconnectModSource", summary = "Forget your key",
            description = "What is installed from there stays, but gets no updates anymore.")
    public SourceView disconnect(@PathParam("source") Source source) {
        return SourceView.of(sources.disconnect(actor.get(), source));
    }

    @Schema(name = "NewModSourceKey", requiredProperties = {"key"})
    record NewKey(String key) {

        /** Whatever prints this must not print the key. */
        @Override
        public String toString() {
            return "a key";
        }
    }

    @Schema(name = "ModSource", requiredProperties = {"source", "needsKey", "connected"})
    record SourceView(Source source, @Schema(description = "Whether it only answers to somebody with a key") boolean needsKey,
            @Schema(description = "Whether mods and modpacks can come from there") boolean connected) {

        private static SourceView of(SourceNow now) {
            return new SourceView(now.source(), now.needsKey(), now.connected());
        }
    }
}
