package chunkyard.adapter.rest;

import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.account.Actor;

@Path("/api/v1/me")
class MeResource {

    private final CurrentActor actor;

    MeResource(CurrentActor actor) {
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "getMe", summary = "Who is signed in")
    public Me get() {
        Actor me = actor.get();
        return new Me(me.id().value(), me.name(), me.admin());
    }

    @Schema(requiredProperties = {"id", "name", "admin"})
    record Me(UUID id, String name, boolean admin) {
    }
}
