package chunkyard.core.account.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import chunkyard.core.account.Account;

public interface Accounts {

    Optional<Account> find(String issuer, String subject);

    /** By name. */
    List<Account> all();

    /**
     * Creates the account, or updates what can have changed about the person. Safe when one person signs in twice at once.
     */
    Account remember(String issuer, String subject, String name, boolean admin, Instant seenAt);
}
