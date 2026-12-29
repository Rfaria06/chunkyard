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
    private static final int ALL = 200;
    private static final int PART = 206;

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

    /**
     * Only a part of what is there.
     *
     * @param to the first byte that is not needed anymore
     */
    public InputStream get(URI address, long from, long to) throws IOException {
        return send(HttpRequest.newBuilder(address).header("Range", "bytes=" + from + "-" + (to - 1)), PART)
                .orElseThrow(() -> new IOException("There is nothing at " + address));
    }

    /** Empty if there is nothing at this address. */
    public Optional<InputStream> find(URI address) throws IOException {
        return send(HttpRequest.newBuilder(address), ALL);
    }

    /** How large something is, in bytes, without downloading it. */
    public long size(URI address) throws IOException {
        HttpRequest question = HttpRequest.newBuilder(address).HEAD().header("User-Agent", name).timeout(PATIENCE).build();
        try {
            HttpResponse<Void> answer = http.send(question, BodyHandlers.discarding());
            if (answer.statusCode() != ALL) {
                throw new IOException(address + " answered with status " + answer.statusCode());
            }
            return answer.headers().firstValueAsLong("Content-Length")
                    .orElseThrow(() -> new IOException("Nobody says how large " + address + " is"));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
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
        return parse(send(request, ALL).orElseThrow(() -> new IOException("There is nothing at " + address)));
    }

    private JsonNode parse(InputStream answer) throws IOException {
        try (answer) {
            return json.readTree(answer);
        } catch (JacksonException e) {
            throw new IOException(e);
        }
    }

    /** @param expected the status of a good answer */
    private Optional<InputStream> send(HttpRequest.Builder request, int expected) throws IOException {
        try {
            HttpRequest question = request.header("User-Agent", name).timeout(PATIENCE).build();
            HttpResponse<InputStream> answer = http.send(question, BodyHandlers.ofInputStream());
            if (answer.statusCode() == expected) {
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
