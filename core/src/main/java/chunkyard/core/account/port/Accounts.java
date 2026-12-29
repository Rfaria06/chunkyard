package chunkyard.core.account.port;

import java.time.Instant;
import java.util.Optional;

import chunkyard.core.account.Account;

public interface Accounts {

    Optional<Account> find(String issuer, String subject);

    /** Creates the account, or updates its name and last seen time. Safe when one person signs in twice at once. */
    Account remember(String issuer, String subject, String name, Instant seenAt);
}
