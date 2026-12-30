package chunkyard.adapter.papermc;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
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
 * Paper, from the download service of PaperMC. For a new Minecraft, there are unfinished builds for weeks before the first
 * stable one.
 */
@ApplicationScoped
class PaperBuilds implements ServerSoftware {

    private static final URI SERVICE = URI.create("https://fill.papermc.io/");
    /** PaperMC wants to be able to reach whoever makes a program that asks it for something. */
    private static final String NAME = "Chunkyard (https://github.com/Rfaria06/chunkyard)";
    private static final Duration FRESH = Duration.ofMinutes(15);
    private static final int MOST_VERSIONS = 100;
    private static final String STABLE = "STABLE";
    /** Asks for all versions at once, as there is one more request for each of them otherwise. */
    private static final String VERSIONS = """
            query($after: String) {
              project(key: "paper") {
                versions(first: 100, after: $after, orderBy: {direction: DESC}) {
                  pageInfo { hasNextPage endCursor }
                  edges { node { key builds(first: 1, orderBy: {direction: DESC}) { edges { node { channel } } } } }
                }
              }
            }""";

    private final Web web;
    private final URI service;
    /** Whether each version has a stable build. */
    private final Memory<Map<String, Boolean>> versions = new Memory<>(FRESH, 1);
    private final Memory<Build> builds = new Memory<>(FRESH, MOST_VERSIONS);

    @Inject
    PaperBuilds(ObjectMapper json) {
        this(json, SERVICE);
    }

    PaperBuilds(ObjectMapper json, URI service) {
        this.web = new Web(json, NAME);
        this.service = service;
    }

    @Override
    public ServerKind kind() {
        return ServerKind.PAPER;
    }

    @Override
    public Set<String> versions() {
        return versions(true);
    }

    @Override
    public Set<String> unfinished() {
        return versions(false);
    }

    private Set<String> versions(boolean finished) {
        return all().entrySet().stream().filter(version -> version.getValue() == finished).map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    private Map<String, Boolean> all() {
        return ask(versions, "the versions of Paper", () -> {
            Map<String, Boolean> stable = new HashMap<>();
            JsonNode page;
            Map<String, String> after = Map.of();
            do {
                page = web.ask(service.resolve("graphql"), Map.of("query", VERSIONS, "variables", after))
                        .required("data").required("project").required("versions");
                page.required("edges").valueStream()
                        .map(edge -> edge.required("node"))
                        .forEach(version -> version.required("builds").required("edges").valueStream()
                                .map(build -> build.required("node").required("channel").asString().equals(STABLE))
                                .forEach(isStable -> stable.put(version.required("key").asString(), isStable)));
                after = Map.of("after", page.required("pageInfo").path("endCursor").asString(""));
            } while (page.required("pageInfo").required("hasNextPage").asBoolean());
            return stable;
        });
    }

    @Override
    public Build newest(String version) {
        return ask(builds, version, () -> {
            List<JsonNode> all = web.read(service.resolve("v3/projects/paper/versions/" + version + "/builds")).valueStream()
                    .toList();
            return describe(version, all.stream()
                    .filter(build -> build.required("channel").asString().equals(STABLE))
                    .findFirst()
                    .or(() -> all.stream().findFirst())
                    .orElseThrow(() -> new IOException("Paper has no build for " + version)));
        });
    }

    @Override
    public Build build(String version, String name) {
        return ask(builds, version + " " + name, () -> describe(version,
                web.read(service.resolve("v3/projects/paper/versions/" + version + "/builds/" + name))));
    }

    private static Build describe(String version, JsonNode build) {
        JsonNode program = build.required("downloads").required("server:default");
        // Paper looks for Minecraft there, and would otherwise download it again itself.
        return new Build(build.required("id").asString(), "cache/mojang_" + version + ".jar",
                List.of(new Part("server.jar", program.required("url").asString(),
                        program.required("checksums").required("sha256").asString(),
                        program.required("size").asLong())),
                List.of());
    }

    @Override
    public InputStream download(Part part) {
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
