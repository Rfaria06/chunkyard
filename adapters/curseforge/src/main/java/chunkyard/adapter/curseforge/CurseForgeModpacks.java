package chunkyard.adapter.curseforge;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

import org.jboss.logging.Logger;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.Friends;
import chunkyard.core.mod.ModpackContent;
import chunkyard.core.mod.ModpackContent.Item;
import chunkyard.core.mod.ModpackOffer;
import chunkyard.core.mod.ModpackRelease;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.Topic;
import chunkyard.core.mod.port.ModpackCatalog;
import chunkyard.core.server.ServerKind;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Modpacks from CurseForge. Each is a zip with the numbers of its mods, and CurseForge says where those are. */
@ApplicationScoped
class CurseForgeModpacks implements ModpackCatalog {

    private static final Logger LOG = Logger.getLogger(CurseForgeModpacks.class);

    private static final int MODPACKS = 4471;
    private static final int MODS = 6;
    private static final int MOST_OFFERS = 20;
    /** Whoever wants to see more than this can search for it. */
    private static final int MOST_PAGES = 6;
    private static final int MOST_PAGES_OF_FILES = 4;
    private static final String MANIFEST = "manifest.json";
    /** What it calls the topics, in the addresses of its pages. */
    private static final Map<Topic, String> CATEGORIES = Map.of(Topic.ADVENTURE, "adventure-and-rpg", Topic.MAGIC, "magic",
            Topic.MACHINES, "tech");
    /** What a modpack calls the software that loads its mods, with its build behind it. */
    private static final Map<String, ServerKind> LOADERS = Map.of("fabric-", ServerKind.FABRIC, "neoforge-",
            ServerKind.NEOFORGE, "forge-", ServerKind.FORGE);
    /** The end of what most of them call a version, such as "Better Game 1.20.1 - v2.4.1". */
    private static final Pattern NUMBER = Pattern.compile("(?:^|.*[\\s_-])[vV]?(\\d+(?:\\.\\d+)+[\\w.+-]*)");

    private final CurseForge curseForge;
    private final ObjectMapper json;

    CurseForgeModpacks(CurseForge curseForge, ObjectMapper json) {
        this.curseForge = curseForge;
        this.json = json;
    }

    @Override
    public Source source() {
        return Source.CURSEFORGE;
    }

    /** It cannot leave out what no server can have, so that is done here, always from the beginning. */
    @Override
    public List<ModpackOffer> search(Topic topic, Collection<String> minecraft, String words, int skip) {
        // It has no category for this.
        String wanted = topic == Topic.BUILDING ? (words + " build").strip() : words;
        String question = "mods/search?gameId=" + CurseForge.MINECRAFT + "&classId=" + MODPACKS + category(topic)
                + "&pageSize=" + CurseForge.PAGE + CurseForgeMods.order(wanted);
        List<ModpackOffer> offers = new ArrayList<>();
        for (int page = 0; page < MOST_PAGES && offers.size() < skip + MOST_OFFERS; page++) {
            List<JsonNode> found = curseForge.list(question + "&index=" + page * CurseForge.PAGE);
            found.stream().filter(modpack -> modpack.path("allowModDistribution").asBoolean(true))
                    .flatMap(modpack -> offer(modpack, minecraft).stream()).forEach(offers::add);
            if (found.size() < CurseForge.PAGE) {
                break;
            }
        }
        return offers.stream().skip(skip).limit(MOST_OFFERS).toList();
    }

    private String category(Topic topic) {
        return !CATEGORIES.containsKey(topic) ? "" : curseForge
                .list("categories?gameId=" + CurseForge.MINECRAFT + "&classId=" + MODPACKS).stream()
                .filter(category -> category.path("slug").asString("").equals(CATEGORIES.get(topic)))
                .map(category -> "&categoryId=" + category.required("id").asLong()).findFirst().orElse("");
    }

    private static Optional<ModpackOffer> offer(JsonNode modpack, Collection<String> possible) {
        long main = modpack.path("mainFileId").asLong(0);
        return modpack.path("latestFilesIndexes").valueStream()
                .filter(file -> possible.contains(file.path("gameVersion").asString("")))
                // Older ones do not say what they need.
                .filter(file -> file.path("modLoader").asInt(0) == 0
                        || CurseForgeMods.LOADERS.containsValue(file.path("modLoader").asInt(0)))
                .max(Comparator.comparing((JsonNode file) -> file.path("fileId").asLong(0) == main)
                        .thenComparing(file -> file.path("fileId").asLong(0)))
                .map(file -> new ModpackOffer(Source.CURSEFORGE, modpack.required("id").asString(),
                        modpack.required("name").asString(), modpack.path("summary").asString(""),
                        Optional.of(file.required("gameVersion").asString()), OptionalInt.empty(),
                        modpack.path("downloadCount").asLong(0), CurseForgeMods.page(modpack)));
    }

    @Override
    public List<ModpackRelease> releases(String project) {
        Optional<Long> number = CurseForge.number(project);
        List<CurseFile> files = new ArrayList<>();
        for (int page = 0; number.isPresent() && page < MOST_PAGES_OF_FILES; page++) {
            List<JsonNode> found = curseForge.list("mods/" + number.get() + "/files?pageSize=" + CurseForge.PAGE + "&index="
                    + page * CurseForge.PAGE);
            found.stream().map(CurseFile::of).forEach(files::add);
            if (found.size() < CurseForge.PAGE) {
                break;
            }
        }
        return files.stream().filter(CurseFile::isUsable).flatMap(file -> release(file).stream())
                .sorted(Comparator.comparing(ModpackRelease::published).reversed()).toList();
    }

    private static Optional<ModpackRelease> release(CurseFile file) {
        if (file.address().isEmpty() || file.sha1().isEmpty() || file.minecraft().isEmpty()
                || file.tags().contains("Quilt") && file.kind().isEmpty()) {
            return Optional.empty();
        }
        // Those that say nothing are from the time when there was only Forge.
        return Optional.of(new ModpackRelease(Source.CURSEFORGE, String.valueOf(file.project()), String.valueOf(file.id()),
                number(file), file.maturity(), file.published(), file.minecraft().get(),
                file.kind().orElse(ServerKind.FORGE), "https://www.curseforge.com/projects/" + file.project(),
                file.address().get(), file.sha1(), file.size()));
    }

    /** Only what changes from version to version, if that can be found in the title. */
    static String number(CurseFile file) {
        String title = file.title().replaceFirst("(?i)\\.zip$", "");
        Matcher number = NUMBER.matcher(title);
        return number.matches() && !file.tags().contains(number.group(1)) ? number.group(1) : title;
    }

    @Override
    public ModpackContent look(ModpackRelease release) {
        JsonNode manifest = CurseForge.ask(() -> json.readTree(curseForge.zip(release.address(), release.size())
                .read(MANIFEST).orElseThrow(() -> new IOException("There is no list of mods in " + release.address()))));
        JsonNode game = manifest.required("minecraft");
        String loader = game.path("modLoaders").valueStream()
                .max(Comparator.comparing(one -> one.path("primary").asBoolean(false)))
                .map(one -> one.path("id").asString("")).orElse("");
        String start = LOADERS.keySet().stream().filter(loader::startsWith).findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.MODPACK_IMPOSSIBLE));
        String version = manifest.path("version").asString("").strip();
        return new ModpackContent(manifest.path("name").asString("").strip(), version.isEmpty() ? release.number() : version,
                game.required("version").asString(), LOADERS.get(start), loader.substring(start.length()),
                items(manifest.path("files").valueStream().toList()),
                List.of(manifest.path("overrides").asString("overrides")));
    }

    private List<Item> items(List<JsonNode> wanted) {
        Map<Long, CurseFile> files = curseForge
                .all("mods/files", "fileIds", wanted.stream().map(file -> file.required("fileID").asLong()).toList())
                .stream().map(CurseFile::of).collect(Collectors.toMap(CurseFile::id, Function.identity(), (one, _) -> one));
        Map<Long, JsonNode> projects = curseForge
                .all("mods", "modIds", wanted.stream().map(file -> file.required("projectID").asLong()).toList())
                .stream().collect(Collectors.toMap(mod -> mod.required("id").asLong(), Function.identity(), (one, _) -> one));
        List<Item> items = new ArrayList<>();
        for (JsonNode one : wanted) {
            CurseFile file = files.get(one.required("fileID").asLong());
            if (file == null || file.sha1().isEmpty()) {
                LOG.warnf("CurseForge does not have the file %s of a modpack anymore", one.required("fileID"));
                continue;
            }
            Optional<JsonNode> project = Optional.ofNullable(projects.get(file.project()));
            boolean isMod = project.map(mod -> mod.path("classId").asInt(MODS)).orElse(MODS) == MODS;
            items.add(new Item((isMod ? "mods/" : "resourcepacks/") + file.name(), file.sha1(), file.size(), file.address(),
                    project.map(CurseForgeMods::page).orElse("https://www.curseforge.com/projects/" + file.project())
                            + "/files/" + file.id(),
                    isMod && file.friends() != Friends.ONLY_THEY_USE_IT));
        }
        return items;
    }

    @Override
    public String news(ModpackRelease release) {
        return CurseForgeMods.news(curseForge, Long.parseLong(release.project()), Long.parseLong(release.id()));
    }

    @Override
    public Optional<byte[]> picture(String project) {
        return CurseForge.number(project).flatMap(curseForge::picture);
    }

    @Override
    public InputStream download(ModpackRelease release) {
        return curseForge.download(release.address());
    }

    @Override
    public InputStream download(Item item) {
        return curseForge.download(item.address().orElseThrow(() -> new ChunkyardException(ErrorCode.DOWNLOAD_FAILED)));
    }
}
