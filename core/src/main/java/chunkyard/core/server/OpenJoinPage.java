package chunkyard.core.server;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;

/** For friends who only have the link. */
@UseCase
public final class OpenJoinPage {

    private final ServerFleet fleet;
    private final ServerProperties properties;
    private final FriendVersions versions;

    public OpenJoinPage(ServerFleet fleet, ServerProperties properties, FriendVersions versions) {
        this.fleet = fleet;
        this.properties = properties;
        this.versions = versions;
    }

    public JoinPage open(JoinKey key) {
        return fleet.all().stream()
                .filter(now -> now.server().joinKey().equals(key))
                .findFirst()
                .map(now -> new JoinPage(now.server().name(), now.server().picture(), now.server().version(),
                        versions.of(now.server()), now.server().owner(), now.server().port(),
                        now.status().state() == ServerState.ONLINE, now.status().paused(), now.status().players().size(),
                        properties.isOpen(now.server().id())))
                .orElseThrow(() -> new ChunkyardException(ErrorCode.JOIN_LINK_UNKNOWN));
    }
}
