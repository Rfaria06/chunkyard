package chunkyard.adapter.curseforge;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.InputStream;
import java.net.URLEncoder;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.Maturity;
import chunkyard.core.mod.Offer;
import chunkyard.core.mod.Release;
import chunkyard.core.mod.Release.Jar;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.port.ModCatalog;
import chunkyard.core.server.ServerKind;
import tools.jackson.databind.JsonNode;

/** Mods from CurseForge. Its plugins are not in here, because it does not say well enough what they are made for. */
@ApplicationScoped
class CurseForgeMods implements ModCatalog {

    private static final int MODS = 6;
    private static final int MOST_OFFERS = 20;
    private static final int BY_POPULARITY = 2;
    private static final int BY_RELEVANCE = 13;
    /** The number that CurseForge gave to what loads the mods. */
    static final Map<ServerKind, Integer> LOADERS = Map.of(ServerKind.FORGE, 1, ServerKind.FABRIC, 4,
            ServerKind.NEOFORGE, 6);
    private static final String MARK = Source.CURSEFORGE.mark();

    private final CurseForge curseForge;

    CurseForgeMods(CurseForge curseForge) {
        this.curseForge = curseForge;
    }

    @Override
    public Source source() {
        return Source.CURSEFORGE;
    }

    @Override
    public List<Offer> search(Target target, String words, int skip) {
        if (!LOADERS.containsKey(target.kind())) {
            return List.of();
        }
        return curseForge.list("mods/search?gameId=" + CurseForge.MINECRAFT + "&classId=" + MODS + fitting(target)
                + "&index=" + skip + "&pageSize=" + MOST_OFFERS + order(words)).stream()
                .map(mod -> new Offer(MARK + mod.required("id").asLong(), mod.required("name").asString(),
                        mod.path("summary").asString(""), Optional.empty(), mod.path("downloadCount").asLong(0), page(mod)))
                .toList();
    }

    private static String fitting(Target target) {
        return "&gameVersion=" + URLEncoder.encode(target.version(), UTF_8) + "&modLoaderType=" + LOADERS.get(target.kind());
    }

    static String order(String words) {
        return "&sortOrder=desc&sortField=" + (words.isEmpty() ? BY_POPULARITY
                : BY_RELEVANCE + "&searchFilter=" + URLEncoder.encode(words, UTF_8));
    }

    static String page(JsonNode mod) {
        return Optional.of(mod.path("links").path("websiteUrl").asString("")).filter(page -> page.startsWith("https://"))
                .orElseGet(() -> "https://www.curseforge.com/projects/" + mod.required("id").asLong());
    }

    @Override
    public Optional<Release> newest(Target target, String project) {
        Optional<Long> number = CurseForge.number(project.substring(MARK.length()));
        if (number.isEmpty() || !LOADERS.containsKey(target.kind())) {
            return Optional.empty();
        }
        Optional<CurseFile> newest = curseForge
                .list("mods/" + number.get() + "/files?pageSize=" + CurseForge.PAGE + fitting(target)).stream()
                .map(CurseFile::of)
                .filter(CurseForgeMods::isJar)
                .min(Comparator.comparing(CurseFile::maturity).thenComparing(CurseFile::id, Comparator.reverseOrder()));
        return newest.flatMap(file -> curseForge.find("mods/" + number.get()).map(mod -> release(mod, file)));
    }

    /** Without a checksum, nobody could tell whether it is the right file. */
    private static boolean isJar(CurseFile file) {
        return file.isUsable() && file.name().endsWith(".jar") && !file.sha1().isEmpty();
    }

    private static Release release(JsonNode mod, CurseFile file) {
        String id = MARK + file.project() + ":" + file.id();
        String page = page(mod);
        return new Release(MARK + file.project(), id, mod.required("name").asString(), file.title(), file.maturity(),
                file.published(), file.friends(), file.needs().stream().map(need -> MARK + need).toList(),
                file.conflicts().stream().map(other -> MARK + other).toList(),
                file.address().isPresent() ? page : page + "/files/" + file.id(),
                new Jar(file.name(), file.address().isPresent() ? id : "", file.sha1(), "", file.size()));
    }

    /** It never finds a mod by its file, so Chunkyard writes down which one it has installed. */
    @Override
    public Map<String, Release> recognise(ServerKind kind, Collection<String> sha1s) {
        return Map.of();
    }

    @Override
    public Map<String, Release> fitting(Target target, Collection<Release> releases) {
        if (releases.isEmpty() || !LOADERS.containsKey(target.kind())) {
            return Map.of();
        }
        Map<Long, Maturity> now = new HashMap<>();
        curseForge.all("mods/files", "fileIds", releases.stream().flatMap(release -> parts(release.id()).stream())
                .map(Parts::file).toList()).stream().map(CurseFile::of)
                .forEach(file -> now.put(file.project(), file.maturity()));
        Map<Long, JsonNode> mods = new HashMap<>();
        curseForge.all("mods", "modIds", releases.stream().flatMap(release -> parts(release.id()).stream())
                .map(Parts::project).toList()).forEach(mod -> mods.put(mod.required("id").asLong(), mod));
        List<Long> newest = mods.entrySet().stream()
                .flatMap(mod -> newest(target, mod.getValue(), now.getOrDefault(mod.getKey(), Maturity.RELEASE)).stream())
                .toList();
        Map<String, Release> fitting = new HashMap<>();
        curseForge.all("mods/files", "fileIds", newest).stream().map(CurseFile::of)
                .filter(CurseForgeMods::isJar)
                .map(file -> release(mods.get(file.project()), file))
                .forEach(release -> fitting.put(release.project(), release));
        return fitting;
    }

    /** It lists the newest file for each version of the game with every mod, so one question is enough for all of them. */
    private static Optional<Long> newest(Target target, JsonNode mod, Maturity atLeast) {
        return mod.path("latestFilesIndexes").valueStream()
                .filter(file -> file.path("gameVersion").asString("").equals(target.version()))
                .filter(file -> file.path("modLoader").asInt(0) == LOADERS.get(target.kind()))
                .filter(file -> CurseFile.maturityOf(file.path("releaseType").asInt(1)).compareTo(atLeast) <= 0)
                .map(file -> file.required("fileId").asLong())
                .max(Comparator.naturalOrder());
    }

    @Override
    public String news(String release) {
        return parts(release).map(parts -> news(curseForge, parts.project(), parts.file())).orElse("");
    }

    /** It writes in HTML, and only the text of that is good for anybody here. */
    static String news(CurseForge curseForge, long project, long file) {
        return curseForge.find("mods/" + project + "/files/" + file + "/changelog?stripped=true")
                .map(text -> text.asString(""))
                .map(text -> text.replaceAll("(?i)<li[^>]*>", "\n- ").replaceAll("(?i)<br[^>]*>|</p>|</h\\d>|</ul>|</div>", "\n")
                        .replaceAll("<[^>]*>", "").replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
                        .replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
                        .replaceAll("\\n\\s*\\n\\s*", "\n\n").strip())
                .orElse("");
    }

    @Override
    public Optional<byte[]> picture(String project) {
        return CurseForge.number(project.substring(MARK.length())).flatMap(curseForge::picture);
    }

    /** The address of the file is asked for again, because it could not be written down. */
    @Override
    public InputStream download(Jar jar) {
        return curseForge.download(parts(jar.address())
                .flatMap(file -> curseForge.find("mods/" + file.project() + "/files/" + file.file() + "/download-url"))
                .map(address -> address.asString(""))
                .orElseThrow(() -> new ChunkyardException(ErrorCode.DOWNLOAD_FAILED)));
    }

    /** The two numbers in what Chunkyard calls a version of a mod. */
    private static Optional<Parts> parts(String id) {
        String[] parts = id.split(":");
        return parts.length != 3 ? Optional.empty()
                : CurseForge.number(parts[1]).flatMap(project -> CurseForge.number(parts[2])
                        .map(file -> new Parts(project, file)));
    }

    private record Parts(long project, long file) {
    }
}
