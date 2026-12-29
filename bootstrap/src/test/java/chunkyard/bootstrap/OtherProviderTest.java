package chunkyard.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

/** A provider whose tokens expire almost at once, and which puts the groups into the ID token, not the user info. */
@QuarkusTest
@TestProfile(OtherProviderTest.OtherProvider.class)
class OtherProviderTest {

    @TestHTTPResource
    URI app;

    @Test
    void requestsSentSideBySideSurviveTheRenewal() throws Exception {
        String oldSession;
        try (Visitor visitor = new Visitor(app)) {
            visitor.signIn("alex", "/");
            oldSession = visitor.sessionCookie().value;
        }

        HttpResponse<String> first = getMe(oldSession);
        String newSession = first.headers().allValues("Set-Cookie").stream()
                .filter(cookie -> cookie.matches("q_session=[^;]+;.*"))
                .map(cookie -> cookie.substring("q_session=".length(), cookie.indexOf(';')))
                .findFirst().orElseThrow();
        HttpResponse<String> second = getMe(oldSession);

        assertThat(newSession).isNotEqualTo(oldSession);
        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(second.statusCode()).isEqualTo(200);
        assertThat(getMe(newSession).statusCode()).isEqualTo(200);
    }

    @Test
    void groupsFromTheIdTokenCountToo() throws Exception {
        try (Visitor visitor = new Visitor(app)) {
            visitor.signIn("alex", "/");
            assertThat(getMe(visitor.sessionCookie().value).body()).contains("\"admin\":true");
        }
    }

    private HttpResponse<String> getMe(String session) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(app.resolve("/api/v1/me"))
                    .header("Cookie", "q_session=" + session).build(), BodyHandlers.ofString());
        }
    }

    public static class OtherProvider implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.oidc.token.refresh-token-time-skew", "1H",
                    "chunkyard.oidc.groups-claim", "id_token_groups");
        }
    }
}
