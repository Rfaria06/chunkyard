package chunkyard.internet;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpClient.Redirect;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.Optional;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** How adapters ask services on the internet. Whatever goes wrong ends in an {@link IOException}. */
public final class Web {

    /** For the answer to begin. A download may take as long as it needs. */
    private static final Duration PATIENCE = Duration.ofSeconds(15);

    private final ObjectMapper json;
    private final String name;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(PATIENCE)
            .followRedirects(Redirect.NORMAL)
            .build();

    public Web(ObjectMapper json) {
        this(json, "Chunkyard");
    }

    /** @param name how Chunkyard introduces itself, for services that want to know more than that */
    public Web(ObjectMapper json, String name) {
        this.json = json;
        this.name = name;
    }

    public InputStream get(URI address) throws IOException {
        return find(address).orElseThrow(() -> new IOException("There is nothing at " + address));
    }

    /** Empty if there is nothing at this address. */
    public Optional<InputStream> find(URI address) throws IOException {
        return send(HttpRequest.newBuilder(address));
    }

    public JsonNode read(URI address) throws IOException {
        return findJson(address).orElseThrow(() -> new IOException("There is nothing at " + address));
    }

    /** Empty if there is nothing at this address. */
    public Optional<JsonNode> findJson(URI address) throws IOException {
        Optional<InputStream> answer = find(address);
        return answer.isEmpty() ? Optional.empty() : Optional.of(parse(answer.get()));
    }

    /** Sends something as JSON and reads the answer. */
    public JsonNode ask(URI address, Object question) throws IOException {
        HttpRequest.Builder request = HttpRequest.newBuilder(address)
                .header("Content-Type", "application/json")
                .POST(BodyPublishers.ofByteArray(json.writeValueAsBytes(question)));
        return parse(send(request).orElseThrow(() -> new IOException("There is nothing at " + address)));
    }

    private JsonNode parse(InputStream answer) throws IOException {
        try (answer) {
            return json.readTree(answer);
        } catch (JacksonException e) {
            throw new IOException(e);
        }
    }

    private Optional<InputStream> send(HttpRequest.Builder request) throws IOException {
        try {
            HttpRequest question = request.header("User-Agent", name).timeout(PATIENCE).build();
            HttpResponse<InputStream> answer = http.send(question, BodyHandlers.ofInputStream());
            if (answer.statusCode() == 200) {
                return Optional.of(answer.body());
            }
            answer.body().close();
            if (answer.statusCode() == 404) {
                return Optional.empty();
            }
            throw new IOException(question.uri() + " answered with status " + answer.statusCode());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }
}
