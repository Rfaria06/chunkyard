package chunkyard.core.installation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.account.AccountId;
import chunkyard.core.account.Actor;

class ShowInstallationTest {

    private final InstallationDetails details = new InstallationDetails("1.0", "auth.example.com");
    private final ShowInstallation showInstallation = new ShowInstallation(details);

    @Test
    void anAdminSeesTheDetails() {
        assertThat(showInstallation.show(actor(true))).isEqualTo(details);
    }

    @Test
    void anyoneElseIsRefused() {
        assertThatExceptionOfType(ChunkyardException.class)
                .isThrownBy(() -> showInstallation.show(actor(false)))
                .extracting(ChunkyardException::code)
                .isEqualTo(ErrorCode.ADMIN_ONLY);
    }

    private static Actor actor(boolean admin) {
        return new Actor(new AccountId(UUID.randomUUID()), "alex", admin);
    }
}
