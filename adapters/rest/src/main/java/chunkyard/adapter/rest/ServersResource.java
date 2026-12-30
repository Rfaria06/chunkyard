package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import chunkyard.core.account.Actor;
import chunkyard.core.arrival.ImportServer;
import chunkyard.core.backup.ManageArchive;
import chunkyard.core.mod.ManageModpacks;
import chunkyard.core.mod.Source;
import chunkyard.core.server.CheckConnection.Connection;
import chunkyard.core.server.CheckConnection;
import chunkyard.core.server.ControlServer;
import chunkyard.core.server.CreateServer;
import chunkyard.core.server.NewServer;
import chunkyard.core.server.NewServerOptions;
import chunkyard.core.server.ServerDay;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.ViewServers;

import io.smallrye.common.annotation.RunOnVirtualThread;

@Path("/api/v1/servers")
class ServersResource {

    private final ViewServers viewServers;
    private final CreateServer createServer;
    private final ControlServer controlServer;
    private final CheckConnection checkConnection;
    private final ManageModpacks modpacks;
    private final ImportServer imports;
    private final ManageArchive archive;
    private final CurrentActor actor;
    private final Addresses addresses;

    ServersResource(ViewServers viewServers, CreateServer createServer, ControlServer controlServer,
            CheckConnection checkConnection, ManageModpacks modpacks, ImportServer imports, ManageArchive archive, CurrentActor actor,
            Addresses addresses) {
        this.viewServers = viewServers;
        this.createServer = createServer;
        this.controlServer = controlServer;
        this.checkConnection = checkConnection;
        this.modpacks = modpacks;
        this.imports = imports;
        this.archive = archive;
        this.actor = actor;
        this.addresses = addresses;
    }

    @GET
    @Operation(operationId = "listServers", summary = "Every server you may see, oldest first")
    public List<ServerView> list() {
        return viewServers.all(actor.get()).stream().map(now -> ServerView.of(now, addresses)).toList();
    }

    @POST
    @Operation(operationId = "createServer", summary = "Create a server",
            description = """
                    Answers at once. The status of the server then says how far it is with its first start. With a modpack, it \
                    only starts if you do not have to download any of its files yourself.""")
    public ServerView create(Wish wish) {
        return ServerView.of(create(actor.get(), wish), addresses);
    }

    private ServerNow create(Actor who, Wish wish) {
        if (wish.upload() != null) {
            return imports.create(who, new ServerId(wish.upload()), wish.toNewServer());
        }
        if (wish.modpack() == null || wish.modpack().project() == null) {
            return createServer.create(who, wish.toNewServer());
        }
        return modpacks.create(who, wish.toNewServer(),
                wish.modpack().source() == null ? Source.MODRINTH : wish.modpack().source(), wish.modpack().project());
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

    @GET
    @Path("{id}/day")
    @Operation(operationId = "getServerDay", summary = "How busy a server was in the last 24 hours, and who was there",
            description = """
                    As far as Chunkyard knows, as it does not write this down: how busy it was since Chunkyard was started, and \
                    how many people played at least since the server was.""")
    public DayView day(@PathParam("id") UUID id) {
        return DayView.of(viewServers.day(actor.get(), new ServerId(id)));
    }

    @DELETE
    @Path("{id}")
    @Operation(operationId = "deleteServer", summary = "Delete a server with all of its worlds and backups",
            description = "Answers at once. Whoever is playing gets a countdown first. Nobody can bring it back afterwards.")
    public JobView delete(@PathParam("id") UUID id) {
        return JobView.of(archive.delete(actor.get(), new ServerId(id)));
    }

    @POST
    @Path("{id}/archive")
    @Operation(operationId = "archiveServer", summary = "Put a server into the archive",
            description = """
                    Answers at once. Whoever is playing gets a countdown first. The server is stopped and backed up, and then \
                    its folder is deleted. Of its other backups, only those with a name are kept.""")
    public JobView archive(@PathParam("id") UUID id) {
        return JobView.of(archive.archive(actor.get(), new ServerId(id)));
    }

    @POST
    @Path("{id}/join-link")
    @Operation(operationId = "renewJoinLink", summary = "Make a new link to the page for friends",
            description = "The old link does not work anymore from then on.")
    public ServerView renewJoinLink(@PathParam("id") UUID id) {
        return ServerView.of(controlServer.renewJoinLink(actor.get(), new ServerId(id)), addresses);
    }

    @POST
    @Path("{id}/connection-check")
    @RunOnVirtualThread
    @Operation(operationId = "checkConnection", summary = "Find out whether friends can reach a server from outside",
            description = """
                    Asks the free service mcstatus.io to look at the address of the server, which has to be online. The answer \
                    can be up to a minute old.""")
    public ConnectionView checkConnection(@PathParam("id") UUID id) {
        return ConnectionView.of(checkConnection.check(actor.get(), new ServerId(id), addresses.host()));
    }

    @Schema(name = "Connection", requiredProperties = {"result"})
    record ConnectionView(@Schema(description = "ONLY_AT_HOME if the address means nothing outside of your network")
            CheckConnection.Result result,
            @Schema(description = "The number that the name in your address stands for on the internet") String leadsTo) {

        private static ConnectionView of(Connection connection) {
            return new ConnectionView(connection.result(), connection.leadsTo().orElse(null));
        }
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

    @Schema(name = "ServerDay", requiredProperties = {"crowds", "loads"})
    record DayView(
            @Schema(description = """
                    One for every time that somebody came or went, oldest first. The first can be from before those 24 hours""")
            List<CrowdView> crowds,
            @Schema(description = "One for every minute that it was online, oldest first") List<LoadView> loads) {

        private static DayView of(ServerDay day) {
            return new DayView(day.crowds().stream().map(crowd -> new CrowdView(crowd.at(), crowd.players())).toList(),
                    day.loads().stream().map(load -> new LoadView(load.at(), load.processor(), load.memory())).toList());
        }
    }

    @Schema(name = "ServerCrowd", requiredProperties = {"at", "players"})
    record CrowdView(Instant at, @Schema(description = "How many people were there from then on") int players) {
    }

    @Schema(name = "ServerLoad", requiredProperties = {"at", "processor", "memory"})
    record LoadView(Instant at, @Schema(description = "In percent, as in the health of a server") int processor,
            @Schema(description = "In megabytes") int memory) {
    }

    @Schema(name = "NewServer", requiredProperties = {"name", "licenceAccepted"})
    record Wish(String name,
            @Schema(description = "The normal game if left out") ServerKind kind,
            @Schema(description = "The newest if left out") String version,
            @Schema(description = "Decides about the kind and the version") ModpackChoice modpack,
            @Schema(description = "The id of an uploaded zip to make the server from. Name the kind and version as well")
            UUID upload,
            @Schema(description = "In megabytes, chosen for you if left out") Integer memory,
            @Schema(description = """
                    Whether to start it right away, which it does if this is left out. A world is made with the mods that \
                    are there at that moment, so choose them first if you want some.""") Boolean start,
            @Schema(description = "Whether you accept the Minecraft licence terms, https://www.minecraft.net/en-us/eula")
            Boolean licenceAccepted) {

        private NewServer toNewServer() {
            return new NewServer(name == null ? "" : name, kind == null ? ServerKind.VANILLA : kind,
                    Optional.ofNullable(version), memory == null ? OptionalInt.empty() : OptionalInt.of(memory),
                    !Boolean.FALSE.equals(start), Boolean.TRUE.equals(licenceAccepted));
        }
    }

    @Schema(name = "ModpackChoice", requiredProperties = {"project"})
    record ModpackChoice(@Schema(description = "Modrinth if left out") Source source,
            @Schema(description = "As the search names it") String project) {
    }

    @Schema(name = "ServerOptions", requiredProperties = {"kinds", "suggestedMemory", "minMemory", "maxMemory"})
    record Options(List<KindView> kinds,
            @Schema(description = "In megabytes, like the other two") int suggestedMemory, int minMemory, int maxMemory) {

        private static Options of(NewServerOptions options) {
            return new Options(options.versions().entrySet().stream()
                    .map(kind -> new KindView(kind.getKey(), kind.getValue(), options.unfinished().get(kind.getKey()))).toList(),
                    options.memory().usual(), options.memory().min(), options.memory().max());
        }
    }

    @Schema(name = "ServerKindOptions", requiredProperties = {"kind", "versions", "unfinished"})
    record KindView(ServerKind kind,
            @Schema(description = "Newest first. Empty if those who make this kind possible do not answer right now")
            List<String> versions,
            @Schema(description = """
                    What it can run in addition if you do not mind that Minecraft or the software for this kind is not finished \
                    yet""") List<String> unfinished) {
    }

    @Schema(requiredProperties = {"command"})
    record Command(String command) {

        Command {
            command = command == null ? "" : command;
        }
    }
}
