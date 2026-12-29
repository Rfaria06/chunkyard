package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.List;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import chunkyard.core.mod.OpenPack;
import chunkyard.core.mod.OpenPack.ModpackForFriends;
import chunkyard.core.mod.OpenPack.PackContent;
import chunkyard.core.mod.Source;
import chunkyard.core.server.JoinKey;
import chunkyard.core.server.JoinPage;
import chunkyard.core.server.OpenJoinPage;
import chunkyard.core.server.Picture;
import io.smallrye.common.annotation.RunOnVirtualThread;

/** The only part of the API that needs no sign-in. */
@Path("/api/v1/join/{key}")
class JoinResource {

    private static final String PACK = "application/x-modrinth-modpack+zip";

    private final OpenJoinPage openJoinPage;
    private final OpenPack openPack;
    private final Addresses addresses;

    JoinResource(OpenJoinPage openJoinPage, OpenPack openPack, Addresses addresses) {
        this.openJoinPage = openJoinPage;
        this.openPack = openPack;
        this.addresses = addresses;
    }

    @GET
    @Operation(operationId = "getJoinPage", summary = "What a friend needs to know to join a server")
    public Invitation get(@PathParam("key") String key) {
        JoinPage page = openJoinPage.open(new JoinKey(key));
        return new Invitation(page.server(), page.picture(), page.version(), page.versions(), page.owner(),
                addresses.forPort(page.port()), page.online(), page.paused(), page.playing(),
                page.open(),
                openPack.look(new JoinKey(key)).map(PackView::of).orElse(null));
    }

    @GET
    @Path("pack")
    @Produces(PACK)
    @RunOnVirtualThread
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = PACK, schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @Operation(operationId = "getPack", summary = "All mods that friends need, in one file for their launcher",
            description = "In the format of Modrinth, which most launchers understand. With a modpack, it has that inside.")
    public Response pack(@PathParam("key") String key) {
        JoinKey friend = new JoinKey(key);
        String address = addresses.forPort(openJoinPage.open(friend).port());
        openPack.look(friend).filter(PackContent::hasFile).orElseThrow(NotFoundException::new);
        StreamingOutput pack = out -> openPack.write(friend, address, out);
        return Response.ok(pack, PACK).header(HttpHeaders.CONTENT_DISPOSITION, "attachment").build();
    }

    @Schema(name = "JoinPage", requiredProperties = {"server", "picture", "version", "versions", "owner", "address",
            "online", "paused", "playing", "open"})
    record Invitation(String server, Picture picture, String version,
            @Schema(description = "The versions of the game that can join, newest first") List<String> versions,
            String owner, String address, boolean online,
            @Schema(description = "Whether it takes a break because nobody is there. It goes on as soon as somebody joins")
            boolean paused,
            int playing,
            @Schema(description = "Whether everyone who has the address can join, and not only those somebody added")
            boolean open,
            @Schema(description = "Left out if the normal game is all that friends can use") PackView pack) {
    }

    @Schema(name = "FriendPack", requiredProperties = {"needed", "extras", "hasFile", "onTheirOwn", "without"})
    record PackView(
            @Schema(description = "The mods without which nobody can join. With a modpack, only those added to it")
            List<String> needed,
            @Schema(description = "The mods that make it nicer") List<String> extras,
            @Schema(description = "Whoever has an older one should get it again") Instant changed,
            @Schema(description = "The modpack that friends need as well") FriendModpackView modpack,
            @Schema(description = "Whether there is one file with everything") boolean hasFile,
            @Schema(description = "What friends have to get one by one, because it is not in that file")
            List<OnTheirOwnView> onTheirOwn,
            @Schema(description = "The names of what friends have to turn off in the modpack themselves") List<String> without) {

        private static PackView of(PackContent content) {
            return new PackView(content.needed(), content.extras(), content.changed().orElse(null),
                    content.modpack().map(FriendModpackView::of).orElse(null), content.hasFile(),
                    content.onTheirOwn().stream()
                            .map(mod -> new OnTheirOwnView(mod.name(), mod.page().isEmpty() ? null : mod.page())).toList(),
                    content.without());
        }
    }

    @Schema(name = "FriendMod", requiredProperties = {"name"})
    record OnTheirOwnView(String name, @Schema(description = "Where friends can get it. Left out if nobody knows") String page) {
    }

    @Schema(name = "FriendModpack", requiredProperties = {"source", "project", "release", "name", "number", "page", "whole"})
    record FriendModpackView(Source source, String project, @Schema(description = "Which version friends need") String release,
            String name, @Schema(description = "What its makers call that version") String number,
            @Schema(description = "Where friends get that version") String page,
            @Schema(description = "Whether that is all they need, because nobody has added or turned off a mod")
            boolean whole) {

        private static FriendModpackView of(ModpackForFriends modpack) {
            return new FriendModpackView(modpack.source(), modpack.project(), modpack.release(), modpack.name(),
                    modpack.number(), modpack.page(), modpack.whole());
        }
    }
}
