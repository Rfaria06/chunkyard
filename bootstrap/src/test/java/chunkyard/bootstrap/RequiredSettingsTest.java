package chunkyard.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class RequiredSettingsTest {

    private static final Map<String, String> SIGN_IN = Map.of("CHUNKYARD_OIDC_ISSUER", "https://auth.example.com",
            "CHUNKYARD_OIDC_CLIENT_ID", "chunkyard", "CHUNKYARD_OIDC_CLIENT_SECRET", "secret");

    @Test
    void namesOnlyWhatIsMissing() {
        assertThat(missing(Map.of("CHUNKYARD_OIDC_CLIENT_ID", "chunkyard")))
                .contains("CHUNKYARD_OIDC_ISSUER: the address of your sign-in provider")
                .doesNotContain("CHUNKYARD_OIDC_CLIENT_ID", "CHUNKYARD_S3");
    }

    @Test
    void saysNothingWhenEverythingIsThere() {
        assertThat(missing(SIGN_IN)).isEmpty();
    }

    @Test
    void onlyAsksForAKeyWhenBackupsGoToS3() {
        Map<String, String> settings = new HashMap<>(SIGN_IN);
        settings.put("CHUNKYARD_BACKUPS", "s3");

        assertThat(missing(settings)).contains("CHUNKYARD_S3_ACCESS_KEY", "CHUNKYARD_S3_SECRET_KEY");
    }

    private static String missing(Map<String, String> settings) {
        return new RequiredSettings(name -> Optional.ofNullable(settings.get(name))).describeMissing();
    }
}
