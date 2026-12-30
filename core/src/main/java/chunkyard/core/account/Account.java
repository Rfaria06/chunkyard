package chunkyard.core.account;

import java.time.Instant;

/**
 * A person who has signed in at least once.
 *
 * @param admin whether they were in the admin group the last time
 */
public record Account(AccountId id, String issuer, String subject, String name, boolean admin, Instant lastSeen) {
}
