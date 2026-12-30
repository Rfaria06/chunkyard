package chunkyard.adapter.rest;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.installation.InstallationDetails;
import chunkyard.core.installation.Readiness;
import chunkyard.core.installation.ShowInstallation;

@Path("/api/v1/installation")
class InstallationResource {

    private final ShowInstallation showInstallation;
    private final CurrentActor actor;
    private final Addresses addresses;

    InstallationResource(ShowInstallation showInstallation, CurrentActor actor, Addresses addresses) {
        this.showInstallation = showInstallation;
        this.actor = actor;
        this.addresses = addresses;
    }

    @GET
    @Operation(operationId = "getInstallation", summary = "How this Chunkyard was set up, for admins")
    public Installation get() {
        InstallationDetails details = showInstallation.show(actor.get());
        return new Installation(details.version(), details.signInProvider(), addresses.host());
    }

    @GET
    @Path("readiness")
    @Operation(operationId = "checkInstallation", summary = "Whether this computer has everything to run servers, for admins")
    public ReadinessView check() {
        return ReadinessView.of(showInstallation.check(actor.get()));
    }

    @Schema(requiredProperties = {"version", "signInProvider", "friendsHost"})
    record Installation(String version, String signInProvider,
            @Schema(description = "The name or address under which friends reach the servers") String friendsHost) {
    }

    @Schema(name = "Readiness", requiredProperties = {"freeSpace", "curseForge"})
    record ReadinessView(@Schema(description = "Why no server can run here. Left out if they can") ApiError problem,
            @Schema(description = "Of the computer, in megabytes") Integer memory,
            @Schema(description = "On the disk with the servers, in bytes") long freeSpace,
            @Schema(description = """
                    Whether one broken disk would take the worlds and their backups. Left out if nobody can reach the place for \
                    backups""") Boolean besideWorlds,
            @Schema(description = "Whether mods and modpacks can come from CurseForge as well") boolean curseForge) {

        private static ReadinessView of(Readiness readiness) {
            return new ReadinessView(readiness.problem().map(ApiError::of).orElse(null),
                    readiness.memory().isPresent() ? readiness.memory().getAsInt() : null, readiness.freeSpace(),
                    readiness.besideWorlds().orElse(null), readiness.curseForge());
        }
    }
}
