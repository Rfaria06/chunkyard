package chunkyard.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;

/** The web app's client is generated from openapi.yaml, so that file has to match what the backend really does. */
@QuarkusTest
class ApiDescriptionTest {

    private static final Path COMMITTED = Path.of("../openapi.yaml");

    @TestHTTPResource(value = "/openapi", management = true)
    URI description;

    @Test
    void theCommittedDescriptionIsUpToDate() throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newHttpClient()) {
            String current = client.send(HttpRequest.newBuilder(description).build(), BodyHandlers.ofString()).body();
            if (System.getenv("UPDATE_API_DESCRIPTION") != null) {
                Files.writeString(COMMITTED, current);
            }
            assertThat(current).as("Run `mise run api` to update openapi.yaml").isEqualTo(Files.readString(COMMITTED));
        }
    }
}
