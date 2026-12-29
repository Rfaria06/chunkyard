package chunkyard.adapter.rest;

import java.util.Optional;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import chunkyard.core.mod.ManageMods;
import io.smallrye.common.annotation.RunOnVirtualThread;

/** What there is to choose from, on whatever server. */
@Path("/api/v1/catalog/mods/{project}")
@RunOnVirtualThread
class CatalogResource {

    private final ManageMods mods;
    private final CurrentActor actor;

    CatalogResource(ManageMods mods, CurrentActor actor) {
        this.mods = mods;
        this.actor = actor;
    }

    @GET
    @Path("picture")
    @APIResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "image/*",
            schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @Operation(operationId = "getModPicture", summary = "The picture of a mod")
    public Response picture(@PathParam("project") String project) {
        return show(mods.picture(actor.get(), project).orElseThrow(NotFoundException::new));
    }

    /** It comes from strangers, so only what really is a picture is passed on. */
    static Response show(byte[] picture) {
        return Response.ok(picture, typeOf(picture).orElseThrow(NotFoundException::new)).build();
    }

    private static Optional<String> typeOf(byte[] picture) {
        if (startsWith(picture, 0, 0x89, 'P', 'N', 'G')) {
            return Optional.of("image/png");
        }
        if (startsWith(picture, 0, 0xff, 0xd8, 0xff)) {
            return Optional.of("image/jpeg");
        }
        if (startsWith(picture, 0, 'G', 'I', 'F', '8')) {
            return Optional.of("image/gif");
        }
        return startsWith(picture, 0, 'R', 'I', 'F', 'F') && startsWith(picture, 8, 'W', 'E', 'B', 'P')
                ? Optional.of("image/webp")
                : Optional.empty();
    }

    private static boolean startsWith(byte[] picture, int from, int... bytes) {
        if (picture.length < from + bytes.length) {
            return false;
        }
        for (int i = 0; i < bytes.length; i++) {
            if ((picture[from + i] & 0xff) != bytes[i]) {
                return false;
            }
        }
        return true;
    }
}
