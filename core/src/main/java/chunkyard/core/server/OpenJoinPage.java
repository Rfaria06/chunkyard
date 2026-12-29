package chunkyard.core.server;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;

/** For friends who only have the link. */
@UseCase
public final class OpenJoinPage {

    private final ServerFleet fleet;

    public OpenJoinPage(ServerFleet fleet) {
        this.fleet = fleet;
    }

    public JoinPage open(JoinKey key) {
        return fleet.all().stream()
                .filter(now -> now.server().joinKey().equals(key))
                .findFirst()
                .map(now -> new JoinPage(now.server().name(), now.server().world(), now.server().version(),
                        now.server().owner(), now.server().port(), now.status().state() == ServerState.ONLINE,
                        now.status().players().size()))
                .orElseThrow(() -> new ChunkyardException(ErrorCode.JOIN_LINK_UNKNOWN));
    }
}
