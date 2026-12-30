package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.player.Friend;
import chunkyard.core.player.ListFriends;
import chunkyard.core.server.ServerId;

@Path("/api/v1/friends")
class FriendsResource {

    private final ListFriends friends;
    private final CurrentActor actor;

    FriendsResource(ListFriends friends, CurrentActor actor) {
        this.friends = friends;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "listFriends", summary = "Everybody who can join any of the servers you may see, by name")
    public List<FriendView> list() {
        return friends.all(actor.get()).stream().map(FriendView::of).toList();
    }

    @Schema(name = "Friend", requiredProperties = {"id", "name", "servers"})
    record FriendView(@Schema(description = "The same as in the lists of the servers") UUID id, String name,
            @Schema(description = "The servers they can join") List<UUID> servers,
            @Schema(description = "The server they are playing on right now") UUID playing,
            @Schema(description = "When they joined or left any of them for the last time") Instant lastSeen) {

        private static FriendView of(Friend friend) {
            return new FriendView(friend.profile().id().value(), friend.profile().name(),
                    friend.servers().stream().map(ServerId::value).toList(),
                    friend.playing().map(ServerId::value).orElse(null), friend.lastSeen().orElse(null));
        }
    }
}
