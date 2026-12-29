package chunkyard.core.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import chunkyard.core.account.port.Accounts;

class SignInTest {

    private static final String ISSUER = "https://auth.example.com";
    private static final Instant NOON = Instant.parse("2026-12-29T12:00:00Z");

    private final InMemoryAccounts accounts = new InMemoryAccounts();
    private Instant now = NOON;
    private final SignIn signIn = new SignIn(accounts, "minecraft-admins", () -> now);

    @Test
    void theAdminGroupMakesAnAdmin() {
        assertThat(signIn.recognise(person("alex", "family", "minecraft-admins")).admin()).isTrue();
        assertThat(signIn.recognise(person("robin", "family")).admin()).isFalse();
    }

    @Test
    void leavingTheAdminGroupTakesEffectAtOnce() {
        signIn.recognise(person("alex", "minecraft-admins"));

        assertThat(signIn.recognise(person("alex")).admin()).isFalse();
    }

    @Test
    void aPersonKeepsTheirAccountWhenTheirNameChanges() {
        Actor before = signIn.recognise(new ExternalIdentity(ISSUER, "1", "alex", Set.of()));
        Actor after = signIn.recognise(new ExternalIdentity(ISSUER, "1", "alexandra", Set.of()));

        assertThat(after.id()).isEqualTo(before.id());
        assertThat(after.name()).isEqualTo("alexandra");
    }

    @Test
    void theSameSubjectAtAnotherProviderIsAnotherPerson() {
        Actor here = signIn.recognise(new ExternalIdentity(ISSUER, "1", "alex", Set.of()));
        Actor elsewhere = signIn.recognise(new ExternalIdentity("https://other.example.com", "1", "alex", Set.of()));

        assertThat(elsewhere.id()).isNotEqualTo(here.id());
    }

    @Test
    void anUnchangedAccountIsNotWrittenOnEveryRequest() {
        signIn.recognise(person("alex"));
        now = NOON.plus(Duration.ofMinutes(4));
        signIn.recognise(person("alex"));
        assertThat(accounts.writes).isEqualTo(1);

        now = NOON.plus(Duration.ofMinutes(6));
        signIn.recognise(person("alex"));
        assertThat(accounts.writes).isEqualTo(2);
    }

    private static ExternalIdentity person(String name, String... groups) {
        return new ExternalIdentity(ISSUER, "subject-of-" + name, name, Set.of(groups));
    }

    private static final class InMemoryAccounts implements Accounts {

        private final Map<String, Account> byIdentity = new HashMap<>();
        private int writes;

        @Override
        public Optional<Account> find(String issuer, String subject) {
            return Optional.ofNullable(byIdentity.get(issuer + subject));
        }

        @Override
        public Account remember(String issuer, String subject, String name, Instant seenAt) {
            writes++;
            AccountId id = find(issuer, subject).map(Account::id).orElseGet(() -> new AccountId(UUID.randomUUID()));
            Account account = new Account(id, issuer, subject, name, seenAt);
            byIdentity.put(issuer + subject, account);
            return account;
        }
    }
}
