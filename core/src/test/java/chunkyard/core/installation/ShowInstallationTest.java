package chunkyard.core.installation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.backup.BackupVault;
import chunkyard.core.backup.InMemoryStorage;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.port.SourceKeys;

class ShowInstallationTest {

    private final InstallationDetails details = new InstallationDetails("1.0", "auth.example.com");
    private final Playground ground = new Playground();
    private final Map<Source, String> keys = new ConcurrentHashMap<>();
    private final ShowInstallation showInstallation = new ShowInstallation(details, ground.runtime, ground.folders,
            new BackupVault(new InMemoryStorage(), ground.folders), new SourceKeys() {
                @Override
                public Optional<String> find(Source source) {
                    return Optional.ofNullable(keys.get(source));
                }

                @Override
                public void save(Source source, String key) {
                    keys.put(source, key);
                }

                @Override
                public void delete(Source source) {
                    keys.remove(source);
                }
            });

    @AfterEach
    void close() {
        ground.close();
    }

    @Test
    void anAdminSeesTheDetails() {
        assertThat(showInstallation.show(ground.alex)).isEqualTo(details);
    }

    @Test
    void anAdminSeesWhetherSomethingIsMissing() {
        Readiness readiness = showInstallation.check(ground.alex);

        assertThat(readiness.problem()).isEmpty();
        assertThat(readiness.memory()).hasValue(16_000);
        assertThat(readiness.besideWorlds()).isPresent();
        assertThat(readiness.curseForge()).isFalse();

        keys.put(Source.CURSEFORGE, "a key");
        ground.runtime.goAway();

        assertThat(showInstallation.check(ground.alex)).extracting(Readiness::problem, Readiness::memory, Readiness::curseForge)
                .containsExactly(Optional.of(ErrorCode.SERVERS_CANNOT_RUN), OptionalInt.empty(), true);
    }

    @Test
    void anyoneElseIsRefused() {
        assertRefused(() -> showInstallation.show(ground.robin));
        assertRefused(() -> showInstallation.check(ground.robin));
    }

    private static void assertRefused(Runnable action) {
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(action::run)
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.ADMIN_ONLY);
    }
}
