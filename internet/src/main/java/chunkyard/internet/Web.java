package chunkyard.internet;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** How adapters ask services on the internet. Whatever goes wrong ends in an {@link IOException}. */
public final class Web {

    /** For the answer to begin. A download may take as long as it needs. */
    private static final Duration PATIENCE = Duration.ofSeconds(15);
    private static final int ALL = 200;
    private static final int PART = 206;
    private static final int NOTHING = 404;
    private static final Set<Integer> ELSEWHERE = Set.of(301, 302, 303, 307, 308);
    private static final int MOST_STEPS = 5;

    private final ObjectMapper json;
    private final String name;
    private final Function<URI, Map<String, String>> secrets;
    /** Follows no answer that leads somewhere else, because it would take the secrets along. */
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(PATIENCE).build();

    public Web(ObjectMapper json) {
        this(json, "Chunkyard");
    }

    /** @param name how Chunkyard introduces itself, for services that want to know more than that */
    public Web(ObjectMapper json, String name) {
        this(json, name, _ -> Map.of());
    }

    /**
     * @param secrets what to send along to an address, by the name of the header. An answer can lead to another address, so
     *                it is asked about every one of them
     */
    public Web(ObjectMapper json, Function<URI, Map<String, String>> secrets) {
        this(json, "Chunkyard", secrets);
    }

    private Web(ObjectMapper json, String name, Function<URI, Map<String, String>> secrets) {
        this.json = json;
        this.name = name;
        this.secrets = secrets;
    }

    /** The answer was neither what was asked for nor that there is nothing. */
    public static final class Refused extends IOException {

        private static final long serialVersionUID = 1;

        private final int status;

        Refused(URI address, int status) {
            super(address + " answered with status " + status);
            this.status = status;
        }

        public int status() {
            return status;
        }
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
        HttpResponse<InputStream> answer = send(HttpRequest.newBuilder(address).HEAD());
        answer.body().close();
        if (answer.statusCode() != ALL) {
            throw new Refused(address, answer.statusCode());
        }
        return answer.headers().firstValueAsLong("Content-Length")
                .orElseThrow(() -> new IOException("Nobody says how large " + address + " is"));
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
        HttpResponse<InputStream> answer = send(request);
        if (answer.statusCode() == expected) {
            return Optional.of(answer.body());
        }
        answer.body().close();
        if (answer.statusCode() == NOTHING) {
            return Optional.empty();
        }
        throw new Refused(answer.uri(), answer.statusCode());
    }

    private HttpResponse<InputStream> send(HttpRequest.Builder request) throws IOException {
        HttpRequest first = request.header("User-Agent", name).timeout(PATIENCE).build();
        URI address = first.uri();
        try {
            for (int step = 0; step <= MOST_STEPS; step++) {
                HttpRequest.Builder question = HttpRequest.newBuilder(first, (_, _) -> true).uri(address);
                secrets.apply(address).forEach(question::setHeader);
                HttpResponse<InputStream> answer = http.send(question.build(), BodyHandlers.ofInputStream());
                Optional<String> next = answer.headers().firstValue("Location");
                if (!ELSEWHERE.contains(answer.statusCode()) || next.isEmpty()) {
                    return answer;
                }
                answer.body().close();
                address = next(address, next.get());
            }
            throw new IOException(first.uri() + " leads from one address to the next");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    private static URI next(URI address, String next) throws IOException {
        try {
            URI found = address.resolve(next);
            if (!"https".equals(found.getScheme()) && !address.getScheme().equals(found.getScheme())) {
                throw new IOException(address + " leads to " + found + ", which is less safe");
            }
            return found;
        } catch (IllegalArgumentException e) {
            throw new IOException(e);
        }
    }
}
