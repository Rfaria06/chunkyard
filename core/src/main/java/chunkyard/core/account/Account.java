package chunkyard.core.account;

import java.time.Instant;

/** A person who has signed in at least once. */
public record Account(AccountId id, String issuer, String subject, String name, Instant lastSeen) {
}
