package chunkyard.adapter.fabric;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.port.ServerSoftware;
import chunkyard.internet.Memory;
import chunkyard.internet.Web;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Fabric, put together from the same parts that its own installer uses. That way everything is downloaded before the
 * server starts, and checked.
 */
@ApplicationScoped
class FabricBuilds implements ServerSoftware {

    private static final URI VERSIONS = URI.create("https://meta.fabricmc.net/v2/versions/");
    private static final Duration FRESH = Duration.ofMinutes(15);
    private static final int MOST_VERSIONS = 100;
    /** For what is not downloaded, but made here. */
    private static final String MADE_HERE = "data:application/java-archive;base64,";

    private final Web web;
    private final URI service;
    /** Whether Mojang calls each version finished. */
    private final Memory<Map<String, Boolean>> versions = new Memory<>(FRESH, 1);
    private final Memory<String> newest = new Memory<>(FRESH, 1);
    /** The parts of a build never change. */
    private final Memory<Build> builds = new Memory<>(Duration.ofDays(1), MOST_VERSIONS);

    @Inject
    FabricBuilds(ObjectMapper json) {
        this(json, VERSIONS);
    }

    FabricBuilds(ObjectMapper json, URI service) {
        this.web = new Web(json);
        this.service = service;
    }

    @Override
    public ServerKind kind() {
        return ServerKind.FABRIC;
    }

    @Override
    public Set<String> versions() {
        return versions(true);
    }

    /** Fabric itself is finished, but follows Minecraft while that is still being made. */
    @Override
    public Set<String> unfinished() {
        return versions(false);
    }

    private Set<String> versions(boolean finished) {
        return ask(versions, "the versions for Fabric", () -> web.read(service.resolve("game")).valueStream()
                .collect(Collectors.toMap(version -> version.required("version").asString(),
                        version -> version.required("stable").asBoolean())))
                .entrySet().stream().filter(version -> version.getValue() == finished).map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    /** Every build works with every version of Minecraft. */
    @Override
    public Build newest(String version) {
        String name = ask(newest, "the newest Fabric", () -> web.read(service.resolve("loader")).valueStream()
                .filter(loader -> loader.required("stable").asBoolean())
                .map(loader -> loader.required("version").asString())
                .findFirst()
                .orElseThrow(() -> new IOException("There is no stable Fabric")));
        return build(version, name);
    }

    @Override
    public Build build(String version, String name) {
        return ask(builds, version + " " + name, () -> look(version, name));
    }

    private Build look(String version, String name) throws IOException {
        JsonNode profile = web.read(service.resolve("loader/" + version + "/" + name + "/server/json"));
        List<Part> parts = new ArrayList<>();
        for (JsonNode library : profile.required("libraries")) {
            String path = pathOf(library.required("name").asString());
            URI address = URI.create(library.required("url").asString()).resolve(path);
            parts.add(new Part("libraries/" + path, address.toString(), checksumOf(library, address),
                    library.path("size").asLong(0)));
        }
        byte[] launcher = Launcher.make(profile.required("mainClass").asString(), parts.stream().map(Part::path).toList());
        parts.add(new Part(Launcher.FILE, MADE_HERE + Base64.getEncoder().encodeToString(launcher),
                Launcher.checksum(launcher), launcher.length));
        return new Build(name, "server.jar", parts,
                profile.path("arguments").path("jvm").valueStream().map(JsonNode::asString).toList());
    }

    /** From "group:artifact:version" to where every Maven repository keeps it. */
    private static String pathOf(String library) {
        String[] parts = library.split(":");
        return parts[0].replace('.', '/') + "/" + parts[1] + "/" + parts[2] + "/" + parts[1] + "-" + parts[2] + ".jar";
    }

    /** Fabric's own parts have theirs in a file next to them. */
    private String checksumOf(JsonNode library, URI address) throws IOException {
        if (library.has("sha256")) {
            return library.get("sha256").asString();
        }
        try (InputStream checksum = web.get(URI.create(address + ".sha256"))) {
            return new String(checksum.readNBytes(64), StandardCharsets.US_ASCII);
        }
    }

    @Override
    public InputStream download(Part part) {
        if (part.address().startsWith(MADE_HERE)) {
            return new ByteArrayInputStream(Base64.getDecoder().decode(part.address().substring(MADE_HERE.length())));
        }
        try {
            return web.get(URI.create(part.address()));
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED, e);
        }
    }

    private static <T> T ask(Memory<T> memory, String about, Memory.Question<T> question) {
        try {
            return memory.get(about, question);
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.SOFTWARE_UNREACHABLE, e);
        }
    }
}
