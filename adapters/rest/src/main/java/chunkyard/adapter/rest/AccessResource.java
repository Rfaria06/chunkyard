package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.account.AccountId;
import chunkyard.core.account.Helper;
import chunkyard.core.account.ManageHelpers;
import chunkyard.core.server.ServerId;

/** Who may look after which servers without being an admin. */
@Path("/api/v1/access")
class AccessResource {

    private final ManageHelpers helpers;
    private final CurrentActor actor;

    AccessResource(ManageHelpers helpers, CurrentActor actor) {
        this.helpers = helpers;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "listPeople", summary = "Everybody who has signed in, and the servers they help on")
    public List<PersonView> list() {
        return helpers.list(actor.get()).stream().map(PersonView::of).toList();
    }

    @PUT
    @Path("{person}")
    @Operation(operationId = "setAccess", summary = "Choose which servers somebody helps on",
            description = """
                    A helper can start, stop and restart these servers, use their console, and decide who can join. They see \
                    everything else about them, but cannot change it.""")
    public List<PersonView> set(@PathParam("person") UUID person, Access access) {
        Set<ServerId> servers = access.servers() == null ? Set.of()
                : access.servers().stream().map(ServerId::new).collect(Collectors.toSet());
        return helpers.set(actor.get(), new AccountId(person), servers).stream().map(PersonView::of).toList();
    }

    @Schema(name = "Access", requiredProperties = {"servers"})
    record Access(@Schema(description = "All servers that they help on from now on") List<UUID> servers) {
    }

    @Schema(name = "Person", requiredProperties = {"id", "name", "admin", "lastSeen", "servers"})
    record PersonView(UUID id, @Schema(description = "As the sign-in provider calls them") String name,
            @Schema(description = "Whether they were an admin the last time. Admins can do everything on every server")
            boolean admin, @Schema(description = "When they used Chunkyard for the last time") Instant lastSeen,
            @Schema(description = "The servers they help on") List<UUID> servers) {

        private static PersonView of(Helper helper) {
            return new PersonView(helper.account().id().value(), helper.account().name(), helper.account().admin(),
                    helper.account().lastSeen(), helper.servers().stream().map(ServerId::value).sorted().toList());
        }
    }
}
