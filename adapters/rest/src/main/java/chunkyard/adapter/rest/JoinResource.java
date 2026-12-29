package chunkyard.adapter.rest;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.server.JoinKey;
import chunkyard.core.server.JoinPage;
import chunkyard.core.server.OpenJoinPage;
import chunkyard.core.server.Picture;

/** The only part of the API that needs no sign-in. */
@Path("/api/v1/join/{key}")
class JoinResource {

    private final OpenJoinPage openJoinPage;
    private final Addresses addresses;

    JoinResource(OpenJoinPage openJoinPage, Addresses addresses) {
        this.openJoinPage = openJoinPage;
        this.addresses = addresses;
    }

    @GET
    @Operation(operationId = "getJoinPage", summary = "What a friend needs to know to join a server")
    public Invitation get(@PathParam("key") String key) {
        JoinPage page = openJoinPage.open(new JoinKey(key));
        return new Invitation(page.server(), page.picture(), page.version(), page.owner(), addresses.forPort(page.port()),
                page.online(), page.playing(), page.open());
    }

    @Schema(name = "JoinPage", requiredProperties = {"server", "picture", "version", "owner", "address", "online", "playing",
            "open"})
    record Invitation(String server, Picture picture, String version, String owner, String address, boolean online,
            int playing,
            @Schema(description = "Whether everyone who has the address can join, and not only those somebody added")
            boolean open) {
    }
}
