package chunkyard.adapter.mojang;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpClient.Redirect;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.Optional;

/** Asks Mojang for something. */
final class Web {

    /** For the answer to begin. A download may take as long as it needs. */
    private static final Duration PATIENCE = Duration.ofSeconds(15);

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(PATIENCE)
            .followRedirects(Redirect.NORMAL)
            .build();

    InputStream get(URI address) throws IOException {
        return find(address).orElseThrow(() -> new IOException("There is nothing at " + address));
    }

    /** Empty if there is nothing at this address. */
    Optional<InputStream> find(URI address) throws IOException {
        try {
            HttpResponse<InputStream> answer = http.send(
                    HttpRequest.newBuilder(address).header("User-Agent", "Chunkyard").timeout(PATIENCE).build(),
                    BodyHandlers.ofInputStream());
            if (answer.statusCode() == 200) {
                return Optional.of(answer.body());
            }
            answer.body().close();
            if (answer.statusCode() == 404) {
                return Optional.empty();
            }
            throw new IOException(address + " answered with status " + answer.statusCode());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }
}
