package chunkyard.adapter.rest;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.installation.InstallationDetails;
import chunkyard.core.installation.ShowInstallation;

@Path("/api/v1/installation")
class InstallationResource {

    private final ShowInstallation showInstallation;
    private final CurrentActor actor;

    InstallationResource(ShowInstallation showInstallation, CurrentActor actor) {
        this.showInstallation = showInstallation;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "getInstallation", summary = "How this Chunkyard was set up, for admins")
    public Installation get() {
        InstallationDetails details = showInstallation.show(actor.get());
        return new Installation(details.version(), details.signInProvider());
    }

    @Schema(requiredProperties = {"version", "signInProvider"})
    record Installation(String version, String signInProvider) {
    }
}
