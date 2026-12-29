package chunkyard.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RequiredSettingsTest {

    @Test
    void namesOnlyWhatIsMissing() {
        var settings = new RequiredSettings(name -> !name.equals("CHUNKYARD_OIDC_ISSUER"));

        assertThat(settings.describeMissing())
                .contains("CHUNKYARD_OIDC_ISSUER: the address of your sign-in provider")
                .doesNotContain("CHUNKYARD_OIDC_CLIENT_ID");
    }

    @Test
    void saysNothingWhenEverythingIsThere() {
        assertThat(new RequiredSettings(name -> true).describeMissing()).isEmpty();
    }
}
