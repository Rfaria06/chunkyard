package chunkyard.adapter.modrinth;

import static chunkyard.adapter.modrinth.ModrinthCatalog.ask;
import static chunkyard.adapter.modrinth.ModrinthCatalog.encode;
import static chunkyard.adapter.modrinth.ModrinthCatalog.list;
import static chunkyard.adapter.modrinth.ModrinthCatalog.texts;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.ModpackContent;
import chunkyard.core.mod.ModpackContent.Item;
import chunkyard.core.mod.ModpackOffer;
import chunkyard.core.mod.ModpackRelease;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.Topic;
import chunkyard.core.mod.port.ModpackCatalog;
import chunkyard.core.server.MinecraftVersion;
import chunkyard.core.server.ServerKind;
import chunkyard.internet.Memory;
import chunkyard.internet.RemoteZip;
import chunkyard.internet.Web;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Modpacks from Modrinth. Each is a zip with a list of its mods, and Modrinth or some other place has the mods. */
@ApplicationScoped
class ModrinthModpacks implements ModpackCatalog {

    private static final String PAGES = "https://modrinth.com/modpack/";
    /** What Modrinth calls the software that loads the mods. */
    private static final Map<String, ServerKind> LOADERS = Map.of("fabric", ServerKind.FABRIC, "neoforge",
            ServerKind.NEOFORGE, "forge", ServerKind.FORGE);
    /** Its rules allow modpacks to name files from these places as well. */
    private static final Set<String> OTHER_PLACES = Set.of("github.com", "raw.githubusercontent.com", "gitlab.com");
    private static final String FILE = ".mrpack";
    private static final int MOST_OFFERS = 20;

    private final Web web;
    private final ObjectMapper json;
    private final URI service;
    private final URI files;
    private final ModrinthCatalog catalog;
    private final Memory<List<ModpackOffer>> offers = new Memory<>(Duration.ofMinutes(10), 200);
    private final Memory<List<ModpackRelease>> releases = new Memory<>(Duration.ofMinutes(10), 200);
    /** A version never changes. */
    private final Memory<ModpackContent> contents = new Memory<>(Duration.ofDays(1), 100);

    @Inject
    ModrinthModpacks(ObjectMapper json, ModrinthCatalog catalog) {
        this(json, catalog, ModrinthCatalog.SERVICE, ModrinthCatalog.FILES);
    }

    ModrinthModpacks(ObjectMapper json, ModrinthCatalog catalog, URI service, URI files) {
        this.web = new Web(json);
        this.json = json;
        this.catalog = catalog;
        this.service = service;
        this.files = files;
    }

    @Override
    public Source source() {
        return Source.MODRINTH;
    }

    @Override
    public List<ModpackOffer> search(Topic topic, Collection<String> minecraft, String words, int skip) {
        List<List<String>> filters = new ArrayList<>();
        filters.add(List.of("project_type:modpack"));
        filters.add(LOADERS.keySet().stream().sorted().map(loader -> "categories:" + loader).toList());
        filters.add(minecraft.stream().map(version -> "versions:" + version).toList());
        filters.add(List.of("server_side!=unsupported"));
        String wanted = switch (topic) {
            case ALL -> words;
            // Modrinth has no category for this.
            case BUILDING -> (words + " build").strip();
            case ADVENTURE, MAGIC, MACHINES -> {
                filters.add(List.of("categories:" + (topic == Topic.MACHINES ? "technology" : topic.name().toLowerCase(Locale.ROOT))));
                yield words;
            }
        };
        String question = "search?limit=" + MOST_OFFERS + "&offset=" + skip + "&index="
                + (words.isEmpty() ? "downloads" : "relevance") + "&query=" + encode(wanted)
                + "&facets=" + encode(list(filters.stream().map(ModrinthCatalog::texts)));
        return ask(offers, question, () -> {
            List<JsonNode> hits = web.read(service.resolve(question)).required("hits").valueStream().toList();
            Map<String, JsonNode> newest = newest(hits);
            return hits.stream().map(hit -> offer(hit, Optional.ofNullable(
                    newest.get(hit.required("project_id").asString())), minecraft)).toList();
        });
    }

    /** The newest version of each, because the search does not say how many mods it has. */
    private Map<String, JsonNode> newest(List<JsonNode> hits) throws IOException {
        List<String> ids = hits.stream().map(hit -> hit.path("latest_version").asString("")).filter(id -> !id.isEmpty())
                .toList();
        Map<String, JsonNode> newest = new HashMap<>();
        if (!ids.isEmpty()) {
            web.read(service.resolve("versions?include_changelog=false&ids=" + encode(texts(ids))))
                    .forEach(version -> newest.put(version.required("project_id").asString(), version));
        }
        return newest;
    }

    private static ModpackOffer offer(JsonNode hit, Optional<JsonNode> newest, Collection<String> possible) {
        String project = hit.required("project_id").asString();
        int mods = newest.map(version -> version.path("dependencies").size()).orElse(0);
        return new ModpackOffer(Source.MODRINTH, project, hit.required("title").asString(),
                hit.required("description").asString(),
                newest.flatMap(ModrinthModpacks::minecraftOf).filter(possible::contains),
                mods == 0 ? OptionalInt.empty() : OptionalInt.of(mods), hit.required("downloads").asLong(), PAGES + project);
    }

    /** The newest one if it names several. */
    private static Optional<String> minecraftOf(JsonNode version) {
        return version.path("game_versions").valueStream().map(JsonNode::asString).filter(MinecraftVersion::isFinished)
                .map(MinecraftVersion::new).max(MinecraftVersion::compareTo).map(MinecraftVersion::name);
    }

    @Override
    public List<ModpackRelease> releases(String project) {
        return ask(releases, project, () -> web.findJson(service.resolve("project/" + encode(project)
                + "/version?include_changelog=false&loaders=" + encode(texts(LOADERS.keySet().stream().sorted().toList()))))
                .map(versions -> versions.valueStream().flatMap(version -> release(version).stream()).toList())
                .orElse(List.of()));
    }

    private static Optional<ModpackRelease> release(JsonNode version) {
        Optional<ServerKind> kind = version.required("loaders").valueStream().map(JsonNode::asString)
                .filter(LOADERS::containsKey).map(LOADERS::get).findFirst();
        Optional<JsonNode> file = version.required("files").valueStream()
                .filter(one -> one.required("filename").asString().endsWith(FILE)).findFirst();
        Optional<String> minecraft = minecraftOf(version);
        if (kind.isEmpty() || file.isEmpty() || minecraft.isEmpty()) {
            return Optional.empty();
        }
        String project = version.required("project_id").asString();
        String id = version.required("id").asString();
        return Optional.of(new ModpackRelease(Source.MODRINTH, project, id, version.required("version_number").asString(),
                ModrinthCatalog.maturity(version), ModrinthCatalog.published(version), minecraft.get(), kind.get(),
                PAGES + project + "/version/" + id, file.get().required("url").asString(),
                file.get().required("hashes").required("sha512").asString(), file.get().required("size").asLong()));
    }

    @Override
    public ModpackContent look(ModpackRelease release) {
        return ask(contents, release.id(), () -> {
            requireKnownPlace(release.address());
            byte[] index = new RemoteZip(web, URI.create(release.address()), release.size()).read(ModrinthPack.INDEX)
                    .orElseThrow(() -> new IOException("There is no list of mods in " + release.address()));
            return read(json.readTree(index), release);
        });
    }

    private ModpackContent read(JsonNode index, ModpackRelease release) {
        JsonNode needed = index.required("dependencies");
        Map.Entry<ServerKind, String> loader = ModrinthPack.LOADERS.entrySet().stream()
                .filter(one -> needed.has(one.getValue())).findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.MODPACK_IMPOSSIBLE));
        // Some makers write anything into the file, for example only the version.
        String name = catalog.title(release.project()).orElseGet(() -> index.path("name").asString(""));
        return new ModpackContent(name, release.number(),
                needed.required("minecraft").asString(), loader.getKey(), needed.get(loader.getValue()).asString(),
                index.required("files").valueStream().map(this::item).toList(), List.of("overrides", "server-overrides"));
    }

    private Item item(JsonNode file) {
        List<String> addresses = file.required("downloads").valueStream().map(JsonNode::asString).toList();
        return new Item(file.required("path").asString(), file.required("hashes").required("sha1").asString(),
                file.path("fileSize").asLong(0), addresses.stream().filter(this::isKnownPlace).findFirst(),
                addresses.stream().filter(address -> address.startsWith("https://")).findFirst().orElse(""),
                !file.path("env").path("server").asString("").equals("unsupported"));
    }

    private boolean isKnownPlace(String address) {
        if (address.startsWith(files.toString())) {
            return true;
        }
        try {
            URI uri = URI.create(address);
            return "https".equals(uri.getScheme()) && uri.getHost() != null && OTHER_PLACES.contains(uri.getHost());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Whoever makes a modpack must not decide freely what Chunkyard asks for in the network it runs in. */
    private void requireKnownPlace(String address) throws IOException {
        if (!isKnownPlace(address)) {
            throw new IOException(address + " is no place for modpacks");
        }
    }

    @Override
    public String news(ModpackRelease release) {
        return catalog.news(release.id());
    }

    @Override
    public Optional<byte[]> picture(String project) {
        return catalog.picture(project);
    }

    @Override
    public InputStream download(ModpackRelease release) {
        return download(release.address());
    }

    @Override
    public InputStream download(Item item) {
        return download(item.address().orElseThrow(() -> new ChunkyardException(ErrorCode.DOWNLOAD_FAILED)));
    }

    private InputStream download(String address) {
        try {
            requireKnownPlace(address);
            return web.get(URI.create(address));
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED, e);
        }
    }
}
