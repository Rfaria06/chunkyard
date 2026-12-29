package chunkyard.core.account;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;

/** The person a use case runs for. */
public record Actor(AccountId id, String name, boolean admin) {

    public void requireAdmin() {
        if (!admin) {
            throw new ChunkyardException(ErrorCode.ADMIN_ONLY);
        }
    }
}
