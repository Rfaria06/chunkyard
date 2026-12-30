package chunkyard.core.server;

import java.util.Optional;
import java.util.regex.Pattern;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.server.port.OutsideView;
import chunkyard.core.server.port.OutsideView.Sight;

/** Finds out whether friends can reach a server from outside. Nobody can tell from inside of their own network. */
@UseCase
public final class CheckConnection {

    /** Only means something in the same network, or on the same computer. */
    private static final Pattern PRIVATE = Pattern.compile("localhost|[^.:]+|.*\\.(?:local|localhost|lan|home|internal|fritz\\.box|home\\.arpa)"
            + "|(?:10|127)(?:\\.\\d+){3}|(?:192\\.168|169\\.254|172\\.(?:1[6-9]|2\\d|3[01])"
            + "|100\\.(?:6[4-9]|[7-9]\\d|1[01]\\d|12[0-7]))(?:\\.\\d+){2}"
            + "|\\[?(?:::1|f[cde][0-9a-f]{2}:.*)\\]?", Pattern.CASE_INSENSITIVE);

    private final ServerFleet fleet;
    private final OutsideView outside;

    public CheckConnection(ServerFleet fleet, OutsideView outside) {
        this.fleet = fleet;
        this.outside = outside;
    }

    /**
     * @param host the name or number that friends type into Minecraft
     * @throws ChunkyardException with {@code SERVER_NOT_ONLINE}, because then nobody can reach it in any case
     */
    public Connection check(Actor actor, ServerId id, String host) {
        actor.requireAdmin();
        ServerNow now = fleet.now(id);
        if (now.status().state() != ServerState.ONLINE) {
            throw new ChunkyardException(ErrorCode.SERVER_NOT_ONLINE);
        }
        if (PRIVATE.matcher(host).matches()) {
            return new Connection(Result.ONLY_AT_HOME, Optional.empty());
        }
        Sight sight = outside.look(host, now.server().port());
        return new Connection(sight.reached() ? Result.REACHED : Result.NOT_REACHED, sight.leadsTo());
    }

    /** @param leadsTo the number that the name of the host stands for on the internet */
    public record Connection(Result result, Optional<String> leadsTo) {
    }

    public enum Result {
        REACHED, NOT_REACHED,
        /** The address does not mean anything outside of this network, so nobody there was asked. */
        ONLY_AT_HOME
    }
}
