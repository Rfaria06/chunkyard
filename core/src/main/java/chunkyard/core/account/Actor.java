package chunkyard.core.account;

import java.util.Set;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerId;

/**
 * The person a use case runs for.
 *
 * @param helps the servers that somebody without admin rights may look after
 */
public record Actor(AccountId id, String name, boolean admin, Set<ServerId> helps) {

    public Actor {
        helps = Set.copyOf(helps);
    }

    public Actor(AccountId id, String name, boolean admin) {
        this(id, name, admin, Set.of());
    }

    public void requireAdmin() {
        if (!admin) {
            throw new ChunkyardException(ErrorCode.ADMIN_ONLY);
        }
    }

    public boolean mayHelpOn(ServerId server) {
        return admin || helps.contains(server);
    }

    /** Whoever does not help on a server does not get to know that it exists. */
    public void requireHelper(ServerId server) {
        if (!mayHelpOn(server)) {
            throw new ChunkyardException(ErrorCode.SERVER_NOT_FOUND);
        }
    }

    /** For what has nothing to do with a certain server, but only matters to somebody who looks after one. */
    public void requireHelper() {
        if (!admin && helps.isEmpty()) {
            throw new ChunkyardException(ErrorCode.ADMIN_ONLY);
        }
    }
}
