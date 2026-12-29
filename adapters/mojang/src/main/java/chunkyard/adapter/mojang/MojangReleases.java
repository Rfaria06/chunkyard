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
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.MinecraftReleases;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Reads the same list the Minecraft launcher reads. While Mojang does not answer, the last known list still counts. */
@ApplicationScoped
class MojangReleases implements MinecraftReleases {

    private static final Logger LOG = Logger.getLogger(MojangReleases.class);
    private static final URI LIST = URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
    private static final Duration FRESH = Duration.ofMinutes(15);
    /** For the answer to begin. A download may take as long as it needs. */
    private static final Duration PATIENCE = Duration.ofSeconds(15);

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(PATIENCE)
            .followRedirects(Redirect.NORMAL)
            .build();
    private final ObjectMapper json;
    private final URI list;
    private final Map<String, ServerProgram> programs = new ConcurrentHashMap<>();
    private List<Version> versions = List.of();
    private Instant readAt = Instant.MIN;

    @Inject
    MojangReleases(ObjectMapper json) {
        this(json, LIST);
    }

    MojangReleases(ObjectMapper json, URI list) {
        this.json = json;
        this.list = list;
    }

    @Override
    public List<String> versions() {
        return finished().stream().map(Version::name).toList();
    }

    @Override
    public ServerProgram program(String version) {
        return programs.computeIfAbsent(version, this::readProgram);
    }

    private ServerProgram readProgram(String name) {
        Version version = finished().stream().filter(candidate -> candidate.name().equals(name)).findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.VERSION_UNKNOWN));
        JsonNode details = read(version.details());
        JsonNode server = details.required("downloads").required("server");
        // Mojang only started to name the Java version when it changed for the first time.
        int java = details.path("javaVersion").path("majorVersion").asInt(8);
        return new ServerProgram(server.required("url").asString(), server.required("sha1").asString(),
                server.required("size").asLong(), java);
    }

    @Override
    public InputStream download(ServerProgram program) {
        try {
            return get(URI.create(program.address()));
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED, e);
        }
    }

    private synchronized List<Version> finished() {
        if (readAt.plus(FRESH).isBefore(Instant.now())) {
            try {
                versions = read(list).required("versions").valueStream()
                        .filter(version -> version.required("type").asString().equals("release"))
                        .map(version -> new Version(version.required("id").asString(),
                                URI.create(version.required("url").asString())))
                        .toList();
                readAt = Instant.now();
            } catch (ChunkyardException e) {
                if (versions.isEmpty()) {
                    throw e;
                }
                LOG.warn("Mojang does not answer, so the list of versions may be out of date", e);
            }
        }
        return versions;
    }

    private JsonNode read(URI address) {
        try (InputStream answer = get(address)) {
            return json.readTree(answer);
        } catch (IOException | JacksonException e) {
            throw new ChunkyardException(ErrorCode.MINECRAFT_UNREACHABLE, e);
        }
    }

    private InputStream get(URI address) throws IOException {
        try {
            HttpResponse<InputStream> answer = http.send(
                    HttpRequest.newBuilder(address).header("User-Agent", "Chunkyard").timeout(PATIENCE).build(),
                    BodyHandlers.ofInputStream());
            if (answer.statusCode() != 200) {
                answer.body().close();
                throw new IOException(address + " answered with status " + answer.statusCode());
            }
            return answer.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    private record Version(String name, URI details) {
    }
}
