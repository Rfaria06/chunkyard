package chunkyard.adapter.mojang;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.MinecraftReleases;
import chunkyard.internet.Memory;
import chunkyard.internet.RemoteZip;
import chunkyard.internet.Web;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Reads the same list the Minecraft launcher reads. While Mojang does not answer, the last known list still counts. */
@ApplicationScoped
class MojangReleases implements MinecraftReleases {

    private static final URI LIST = URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
    private static final Duration FRESH = Duration.ofMinutes(15);
    private static final String RELEASE = "release";
    private static final Set<String> TYPES = Set.of(RELEASE, "snapshot");

    private final Web web;
    private final URI list;
    private final ObjectMapper json;
    private final Map<String, ServerProgram> programs = new ConcurrentHashMap<>();
    private final Map<String, OptionalInt> protocols = new ConcurrentHashMap<>();
    private final Memory<List<Version>> versions = new Memory<>(FRESH, 1);

    @Inject
    MojangReleases(ObjectMapper json) {
        this(json, LIST);
    }

    MojangReleases(ObjectMapper json, URI list) {
        this.json = json;
        this.web = new Web(json);
        this.list = list;
    }

    @Override
    public List<String> versions() {
        return all().stream().filter(Version::finished).map(Version::name).toList();
    }

    @Override
    public List<String> unfinished() {
        return all().stream().takeWhile(version -> !version.finished()).map(Version::name).toList();
    }

    @Override
    public ServerProgram program(String version) {
        return programs.computeIfAbsent(version, this::readProgram);
    }

    private ServerProgram readProgram(String name) {
        Version version = all().stream().filter(candidate -> candidate.name().equals(name)).findFirst()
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
            return web.get(URI.create(program.address()));
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED, e);
        }
    }

    @Override
    public OptionalInt protocol(String version) {
        return protocols.computeIfAbsent(version, this::readProtocol);
    }

    /** Mojang only says it inside of the program, since Minecraft 1.14. */
    private OptionalInt readProtocol(String version) {
        ServerProgram program = program(version);
        try {
            return new RemoteZip(web, URI.create(program.address()), program.size()).read("version.json")
                    .map(about -> OptionalInt.of(json.readTree(about).required("protocol_version").asInt()))
                    .orElseGet(OptionalInt::empty);
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.MINECRAFT_UNREACHABLE, e);
        }
    }

    /** Newest first, and only as far back as there were servers. */
    private List<Version> all() {
        try {
            return versions.get("versions", () -> web.read(list).required("versions").valueStream()
                    .filter(version -> TYPES.contains(version.required("type").asString()))
                    .map(version -> new Version(version.required("id").asString(),
                            version.required("type").asString().equals(RELEASE),
                            URI.create(version.required("url").asString())))
                    .toList());
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.MINECRAFT_UNREACHABLE, e);
        }
    }

    private JsonNode read(URI address) {
        try {
            return web.read(address);
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.MINECRAFT_UNREACHABLE, e);
        }
    }

    private record Version(String name, boolean finished, URI details) {
    }
}
