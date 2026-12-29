package chunkyard.adapter.rest;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import chunkyard.core.server.ControlServer;
import chunkyard.core.server.CreateServer;
import chunkyard.core.server.NewServer;
import chunkyard.core.server.NewServerOptions;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ViewServers;

@Path("/api/v1/servers")
class ServersResource {

    private final ViewServers viewServers;
    private final CreateServer createServer;
    private final ControlServer controlServer;
    private final CurrentActor actor;
    private final Addresses addresses;

    ServersResource(ViewServers viewServers, CreateServer createServer, ControlServer controlServer, CurrentActor actor,
            Addresses addresses) {
        this.viewServers = viewServers;
        this.createServer = createServer;
        this.controlServer = controlServer;
        this.actor = actor;
        this.addresses = addresses;
    }

    @GET
    @Operation(operationId = "listServers", summary = "Every server you may see, oldest first")
    public List<ServerView> list() {
        return viewServers.all(actor.get()).stream().map(now -> ServerView.of(now, addresses)).toList();
    }

    @POST
    @Operation(operationId = "createServer", summary = "Create a server and start it",
            description = "Answers at once. The status of the server then says how far it is.")
    public ServerView create(Wish wish) {
        return ServerView.of(createServer.create(actor.get(), wish.toNewServer()), addresses);
    }

    @GET
    @Path("options")
    @Operation(operationId = "getServerOptions", summary = "What a new server can be made of")
    public Options options() {
        return Options.of(createServer.options(actor.get()));
    }

    @GET
    @Path("{id}")
    @Operation(operationId = "getServer", summary = "One server")
    public ServerView get(@PathParam("id") UUID id) {
        return ServerView.of(viewServers.one(actor.get(), new ServerId(id)), addresses);
    }

    @POST
    @Path("{id}/start")
    @Operation(operationId = "startServer", summary = "Start a server")
    public ServerView start(@PathParam("id") UUID id) {
        return ServerView.of(controlServer.start(actor.get(), new ServerId(id)), addresses);
    }

    @POST
    @Path("{id}/stop")
    @Operation(operationId = "stopServer", summary = "Save the world and stop a server",
            description = "Whoever is playing gets a countdown first.")
    public ServerView stop(@PathParam("id") UUID id) {
        return ServerView.of(controlServer.stop(actor.get(), new ServerId(id)), addresses);
    }

    @POST
    @Path("{id}/restart")
    @Operation(operationId = "restartServer", summary = "Stop a server and start it again")
    public ServerView restart(@PathParam("id") UUID id) {
        return ServerView.of(controlServer.restart(actor.get(), new ServerId(id)), addresses);
    }

    @POST
    @Path("{id}/console")
    @APIResponse(responseCode = "204", description = "Typed")
    @Operation(operationId = "typeCommand", summary = "Type a command into the console of a server",
            description = "What the server answers shows up in its console, which is part of the live events.")
    public void type(@PathParam("id") UUID id, Command command) {
        controlServer.type(actor.get(), new ServerId(id), command.command());
    }

    @Schema(name = "NewServer", requiredProperties = {"name", "licenceAccepted"})
    record Wish(String name,
            @Schema(description = "The newest if left out") String version,
            @Schema(description = "In megabytes, chosen for you if left out") Integer memory,
            @Schema(description = "Whether you accept the Minecraft licence terms, https://www.minecraft.net/en-us/eula")
            Boolean licenceAccepted) {

        private NewServer toNewServer() {
            return new NewServer(name == null ? "" : name, Optional.ofNullable(version),
                    memory == null ? OptionalInt.empty() : OptionalInt.of(memory), Boolean.TRUE.equals(licenceAccepted));
        }
    }

    @Schema(name = "ServerOptions", requiredProperties = {"versions", "suggestedMemory", "minMemory", "maxMemory"})
    record Options(@Schema(description = "Newest first") List<String> versions,
            @Schema(description = "In megabytes, like the other two") int suggestedMemory, int minMemory, int maxMemory) {

        private static Options of(NewServerOptions options) {
            return new Options(options.versions(), options.memory().usual(), options.memory().min(),
                    options.memory().max());
        }
    }

    @Schema(requiredProperties = {"command"})
    record Command(String command) {

        Command {
            command = command == null ? "" : command;
        }
    }
}
