package chunkyard.core.account;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Set;

import chunkyard.core.UseCase;
import chunkyard.core.account.port.Accounts;

/** Turns what the sign-in provider says into the actor every other use case works with. */
@UseCase
public final class SignIn {

    /** Runs on every request, so an unchanged account is only written again after this long. */
    private static final Duration LAST_SEEN_PRECISION = Duration.ofMinutes(5);

    private final Accounts accounts;
    private final AccessBook access;
    private final String adminGroup;
    private final InstantSource clock;

    public SignIn(Accounts accounts, AccessBook access, String adminGroup, InstantSource clock) {
        this.accounts = accounts;
        this.access = access;
        this.adminGroup = adminGroup;
        this.clock = clock;
    }

    public Actor recognise(ExternalIdentity identity) {
        Instant now = clock.instant();
        boolean admin = identity.groups().contains(adminGroup);
        Account account = accounts.find(identity.issuer(), identity.subject())
                .filter(known -> known.name().equals(identity.name()) && known.admin() == admin)
                .filter(known -> known.lastSeen().plus(LAST_SEEN_PRECISION).isAfter(now))
                .orElseGet(() -> accounts.remember(identity.issuer(), identity.subject(), identity.name(), admin, now));
        return new Actor(account.id(), account.name(), admin, admin ? Set.of() : access.of(account.id()));
    }
}
