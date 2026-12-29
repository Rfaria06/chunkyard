package chunkyard.adapter.modrinth;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.Friends;
import chunkyard.core.mod.Maturity;
import chunkyard.core.mod.Offer;
import chunkyard.core.mod.Release;
import chunkyard.core.mod.Release.Jar;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.port.ModCatalog;
import chunkyard.core.server.ServerKind;
import chunkyard.internet.Memory;
import chunkyard.internet.Web;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Mods and plugins from Modrinth. It allows 300 questions a minute, so most of them are about many mods at once. */
@ApplicationScoped
class ModrinthCatalog implements ModCatalog {

    static final URI SERVICE = URI.create("https://api.modrinth.com/v2/");
    static final URI FILES = URI.create("https://cdn.modrinth.com/");
    private static final String PAGES = "https://modrinth.com/project/";
    /** What a server of each kind can load, the best first. */
    private static final Map<ServerKind, List<String>> LOADERS = Map.of(
            ServerKind.PAPER, List.of("paper", "spigot", "bukkit"),
            ServerKind.FABRIC, List.of("fabric"),
            ServerKind.NEOFORGE, List.of("neoforge"),
            ServerKind.FORGE, List.of("forge"));
    /** Until this version, NeoForge was the same as Forge. */
    private static final String STILL_THE_SAME = "1.20.1";
    /**
     * Fabric API, without which most mods for Fabric do not start. About one in six does not say so on Modrinth, and it
     * does no harm if a mod could do without.
     */
    private static final String FABRIC_API = "P7dR8mSH";
    private static final int MOST_OFFERS = 20;
    /** Their names have to fit into one address. */
    private static final int MOST_AT_ONCE = 200;
    /** Far more than any picture has. */
    private static final int MOST_BYTES = 1 << 20;

    private final Web web;
    private final URI service;
    private final URI files;
    private final Memory<List<Offer>> offers = new Memory<>(Duration.ofMinutes(10), 200);
    private final Memory<Optional<Project>> projects = new Memory<>(Duration.ofHours(1), 2000);
    private final Memory<Optional<byte[]>> pictures = new Memory<>(Duration.ofHours(12), 300);

    @Inject
    ModrinthCatalog(ObjectMapper json) {
        this(json, SERVICE, FILES);
    }

    ModrinthCatalog(ObjectMapper json, URI service, URI files) {
        this.web = new Web(json);
        this.service = service;
        this.files = files;
    }

    @Override
    public Source source() {
        return Source.MODRINTH;
    }

    @Override
    public List<Offer> search(Target target, String words, int skip) {
        List<List<String>> filters = new ArrayList<>();
        filters.add(List.of("versions:" + target.version()));
        filters.add(loaders(target).stream().map(loader -> "categories:" + loader).toList());
        filters.add(List.of("all_project_types:" + (target.kind() == ServerKind.PAPER ? "plugin" : "mod")));
        filters.add(List.of("server_side!=unsupported"));
        if (words.isEmpty()) {
            // They only help other mods, and come along with those.
            filters.add(List.of("categories!=library"));
        }
        String question = "search?limit=" + MOST_OFFERS + "&offset=" + skip + "&index="
                + (words.isEmpty() ? "downloads" : "relevance") + "&query=" + encode(words)
                + "&facets=" + encode(list(filters.stream().map(ModrinthCatalog::texts)));
        return ask(offers, question, () -> web.read(service.resolve(question)).required("hits").valueStream()
                .map(hit -> {
                    Project project = Project.of(hit.required("project_id").asString(), hit);
                    projects.put(project.id(), Optional.of(project));
                    return new Offer(project.id(), project.name(), hit.required("description").asString(),
                            Optional.of(friends(target.kind(), environments(hit.path("environment")), project)),
                            hit.required("downloads").asLong(), PAGES + project.id());
                })
                .toList());
    }

    private static List<String> loaders(Target target) {
        return target.kind() == ServerKind.NEOFORGE && target.version().equals(STILL_THE_SAME)
                ? List.of("neoforge", "forge") : LOADERS.get(target.kind());
    }

    @Override
    public Optional<Release> newest(Target target, String project) {
        String question = "project/" + encode(project) + "/version?include_changelog=false&loaders="
                + encode(texts(loaders(target))) + "&game_versions=" + encode(texts(List.of(target.version())));
        return ask(() -> {
            Optional<JsonNode> versions = web.findJson(service.resolve(question));
            Optional<JsonNode> best = versions.flatMap(all -> loaders(target).stream()
                    .map(loader -> all.valueStream()
                            .filter(version -> has(version.required("loaders"), loader))
                            .filter(version -> jarOf(version).isPresent())
                            .min(Comparator.comparing(ModrinthCatalog::maturity)
                                    .thenComparing(ModrinthCatalog::published, Comparator.reverseOrder())))
                    .flatMap(Optional::stream)
                    .findFirst());
            return best.isEmpty() ? Optional.empty()
                    : Optional.of(releases(target.kind(), Map.of("", best.get())).get(""));
        });
    }

    @Override
    public Map<String, Release> recognise(ServerKind kind, Collection<String> sha1s) {
        return ask(() -> {
            Map<String, JsonNode> found = new HashMap<>();
            web.ask(service.resolve("version_files"), Map.of("hashes", sha1s, "algorithm", "sha1"))
                    .forEachEntry(found::put);
            return releases(kind, found);
        });
    }

    @Override
    public Map<String, Release> fitting(Target target, Collection<Release> releases) {
        return ask(() -> {
            Map<String, JsonNode> fitting = new HashMap<>();
            Map<Maturity, List<Release>> byMaturity = releases.stream().collect(Collectors.groupingBy(Release::maturity));
            for (Map.Entry<Maturity, List<Release>> some : byMaturity.entrySet()) {
                List<String> maturities = Arrays.stream(Maturity.values())
                        .filter(maturity -> maturity.compareTo(some.getKey()) <= 0)
                        .map(maturity -> maturity.name().toLowerCase(Locale.ROOT))
                        .toList();
                Map<String, Release> left = some.getValue().stream()
                        .collect(Collectors.toMap(release -> release.jar().sha1(), release -> release, (one, _) -> one));
                for (String loader : loaders(target)) {
                    if (left.isEmpty()) {
                        break;
                    }
                    JsonNode answer = web.ask(service.resolve("version_files/update"), Map.of("hashes", left.keySet(),
                            "algorithm", "sha1", "loaders", List.of(loader), "game_versions", List.of(target.version()),
                            "version_types", maturities));
                    Set<String> answered = new HashSet<>();
                    answer.forEachEntry((sha1, version) -> {
                        Release now = left.get(sha1);
                        if (now != null && jarOf(version).isPresent()) {
                            answered.add(sha1);
                            fitting.put(now.project(), version);
                        }
                    });
                    left.keySet().removeAll(answered);
                }
            }
            return releases(target.kind(), fitting);
        });
    }

    @Override
    public String news(String release) {
        return ask(() -> web.read(service.resolve("version/" + encode(release))).path("changelog").asString(""));
    }

    /** Only from the place where Modrinth keeps its files, and only what is a picture. */
    @Override
    public Optional<byte[]> picture(String project) {
        return ask(pictures, project, () -> {
            Optional<String> address = project(project).flatMap(Project::picture);
            if (address.isEmpty() || !address.get().startsWith(files.toString())) {
                return Optional.empty();
            }
            Optional<InputStream> picture = web.find(URI.create(address.get()));
            if (picture.isEmpty()) {
                return Optional.empty();
            }
            try (InputStream in = picture.get()) {
                return Optional.of(in.readNBytes(MOST_BYTES));
            }
        });
    }

    /** A mod could change the notes in its server's folder, but not where Chunkyard downloads something from. */
    @Override
    public InputStream download(Jar jar) {
        try {
            if (!jar.address().startsWith(files.toString())) {
                throw new IOException(jar.address() + " is no file of Modrinth");
            }
            return web.get(URI.create(jar.address()));
        } catch (IOException | IllegalArgumentException e) {
            throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED, e);
        }
    }

    /** Puts versions together with what Modrinth says about their projects. */
    private Map<String, Release> releases(ServerKind kind, Map<String, JsonNode> versions) throws IOException {
        List<String> unknown = versions.values().stream()
                .map(version -> version.required("project_id").asString())
                .distinct()
                .toList();
        for (int from = 0; from < unknown.size() && unknown.size() > 1; from += MOST_AT_ONCE) {
            // One question for many of them. Afterwards each is known.
            List<String> some = unknown.subList(from, Math.min(unknown.size(), from + MOST_AT_ONCE));
            web.read(service.resolve("projects?ids=" + encode(texts(some)))).valueStream()
                    .map(project -> Project.of(project.required("id").asString(), project))
                    .forEach(project -> projects.put(project.id(), Optional.of(project)));
        }
        Map<String, Release> releases = new HashMap<>();
        for (Map.Entry<String, JsonNode> entry : versions.entrySet()) {
            JsonNode version = entry.getValue();
            String id = version.required("project_id").asString();
            Project project = project(id).orElse(new Project(id, version.required("name").asString(), "", Optional.empty()));
            Optional<JsonNode> jar = version.required("files").valueStream()
                    .filter(file -> file.required("hashes").path("sha1").asString("").equals(entry.getKey()))
                    .findFirst()
                    .or(() -> jarOf(version));
            jar.ifPresent(file -> releases.put(entry.getKey(), new Release(id, version.required("id").asString(),
                    project.name(), version.required("version_number").asString(), maturity(version), published(version),
                    friends(kind, environments(version.path("environment")), project),
                    needs(kind, version), related(version, "incompatible"), PAGES + id,
                    new Jar(file.required("filename").asString(), file.required("url").asString(),
                            file.required("hashes").required("sha1").asString(),
                            file.required("hashes").required("sha512").asString(), file.required("size").asLong()))));
        }
        return releases;
    }

    /** What people call a project. Empty if there is none. */
    Optional<String> title(String project) {
        return ask(() -> project(project).map(Project::name));
    }

    private Optional<Project> project(String id) throws IOException {
        return projects.get(id, () -> web.findJson(service.resolve("project/" + encode(id)))
                .map(project -> Project.of(id, project)));
    }

    private static Optional<JsonNode> jarOf(JsonNode version) {
        List<JsonNode> jars = version.required("files").valueStream()
                .filter(file -> file.required("filename").asString().endsWith(".jar"))
                .toList();
        return jars.stream().filter(file -> file.path("primary").asBoolean(false)).findFirst()
                .or(() -> jars.stream().findFirst());
    }

    private static List<String> needs(ServerKind kind, JsonNode version) {
        List<String> needs = related(version, "required");
        boolean silent = version.path("dependencies").valueStream()
                .noneMatch(dependency -> dependency.path("project_id").asString("").equals(FABRIC_API));
        return kind == ServerKind.FABRIC && silent && !version.required("project_id").asString().equals(FABRIC_API)
                ? Stream.concat(needs.stream(), Stream.of(FABRIC_API)).toList()
                : needs;
    }

    private static List<String> related(JsonNode version, String how) {
        return version.path("dependencies").valueStream()
                .filter(dependency -> dependency.required("dependency_type").asString().equals(how))
                .map(dependency -> dependency.path("project_id").asString(""))
                .filter(project -> !project.isEmpty())
                .distinct()
                .toList();
    }

    static Maturity maturity(JsonNode version) {
        return Maturity.valueOf(version.required("version_type").asString().toUpperCase(Locale.ROOT));
    }

    static Instant published(JsonNode version) {
        return Instant.parse(version.required("date_published").asString());
    }

    /** A project names one for all of its versions together, and a version only its own. */
    private static Set<String> environments(JsonNode named) {
        Stream<JsonNode> all = named.isArray() ? named.valueStream() : Stream.of(named);
        return all.map(one -> one.asString("unknown")).filter(one -> !one.equals("unknown")).collect(Collectors.toSet());
    }

    /** What nobody has said about a release is taken from its project. */
    private static Friends friends(ServerKind kind, Set<String> environments, Project project) {
        if (kind == ServerKind.PAPER) {
            // Everybody can join a server with plugins, whatever they have or not. Some plugins are also a mod for the
            // game, but only a few of those do something together.
            boolean together = environments.isEmpty() ? project.clientSide().equals("required")
                    : environments.stream().anyMatch(Set.of("client_and_server", "client_or_server_prefers_both",
                            "server_only_client_optional")::contains);
            return together ? Friends.CAN_ADD_IT : Friends.NOTHING;
        }
        return environments.isEmpty() ? switch (project.clientSide()) {
            case "optional" -> Friends.CAN_ADD_IT;
            case "unsupported" -> Friends.NOTHING;
            default -> Friends.NEED_IT;
        } : environments.stream().map(ModrinthCatalog::friends).min(Comparator.naturalOrder()).orElseThrow();
    }

    private static Friends friends(String environment) {
        return switch (environment) {
            case "client_and_server" -> Friends.NEED_IT;
            case "server_only_client_optional", "client_or_server", "client_or_server_prefers_both",
                    "client_only_server_optional" -> Friends.CAN_ADD_IT;
            case "client_only", "singleplayer_only" -> Friends.ONLY_THEY_USE_IT;
            default -> Friends.NOTHING;
        };
    }

    private static boolean has(JsonNode texts, String text) {
        return texts.valueStream().anyMatch(one -> one.asString().equals(text));
    }

    /** As a list in JSON. None of the texts has quotation marks in it. */
    static String texts(List<String> texts) {
        return list(texts.stream().map(text -> '"' + text + '"'));
    }

    static String list(Stream<String> parts) {
        return parts.collect(Collectors.joining(",", "[", "]"));
    }

    static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    static <T> T ask(Memory<T> memory, String about, Memory.Question<T> question) {
        return ask(() -> memory.get(about, question));
    }

    static <T> T ask(Memory.Question<T> question) {
        try {
            return question.ask();
        } catch (IOException e) {
            // It did answer, and that was the problem.
            throw e.getCause() instanceof ChunkyardException known ? known
                    : new ChunkyardException(ErrorCode.MODS_UNREACHABLE, e);
        }
    }

    private record Project(String id, String name, String clientSide, Optional<String> picture) {

        private static Project of(String id, JsonNode project) {
            return new Project(id, project.required("title").asString(), project.path("client_side").asString(""),
                    Optional.of(project.path("icon_url").asString("")).filter(address -> !address.isEmpty()));
        }
    }
}
