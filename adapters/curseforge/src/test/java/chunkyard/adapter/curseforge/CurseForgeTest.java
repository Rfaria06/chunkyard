package chunkyard.adapter.curseforge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.Friends;
import chunkyard.core.mod.Maturity;
import chunkyard.core.mod.ModpackContent;
import chunkyard.core.mod.ModpackContent.Item;
import chunkyard.core.mod.ModpackOffer;
import chunkyard.core.mod.ModpackRelease;
import chunkyard.core.mod.Offer;
import chunkyard.core.mod.Release;
import chunkyard.core.mod.Release.Jar;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.Topic;
import chunkyard.core.mod.port.ModCatalog.Target;
import chunkyard.core.mod.port.SourceKeys;
import chunkyard.core.server.ServerKind;
import tools.jackson.databind.ObjectMapper;

/** Nobody has tried this with CurseForge itself yet. The answers follow the description of its API. */
class CurseForgeTest {

    private static final Target NEOFORGE = new Target(ServerKind.NEOFORGE, "1.21.1");
    private static final String KEY = "$2a$10$only.for.tests";
    private static final String SHA1 = "a".repeat(40);

    private HttpServer service;
    private HttpServer elsewhere;
    private URI address;
    private volatile Optional<String> key = Optional.of(KEY);
    private CurseForge curseForge;
    private CurseForgeMods mods;
    private CurseForgeModpacks modpacks;
    /** By path, or by path and what the question has to contain. */
    private final Map<String, byte[]> answers = new ConcurrentHashMap<>();
    private final List<String> queries = new CopyOnWriteArrayList<>();
    private final List<String> keysElsewhere = new CopyOnWriteArrayList<>();

    @BeforeEach
    void start() throws IOException {
        elsewhere = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        elsewhere.createContext("/", request -> {
            keysElsewhere.add(String.valueOf(request.getRequestHeaders().getFirst("x-api-key")));
            request.sendResponseHeaders(200, 0);
            request.getResponseBody().write("from elsewhere".getBytes(StandardCharsets.UTF_8));
            request.close();
        });
        elsewhere.start();
        service = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        address = URI.create("http://localhost:" + service.getAddress().getPort() + "/");
        service.createContext("/", request -> {
            String path = request.getRequestURI().getPath();
            String asked = new String(request.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)
                    + request.getRequestURI().getQuery();
            queries.add(path + " " + asked);
            byte[] answer = answers.entrySet().stream()
                    .filter(entry -> entry.getKey().split(" ")[0].equals(path))
                    .filter(entry -> !entry.getKey().contains(" ") || asked.contains(entry.getKey().split(" ")[1]))
                    .map(Map.Entry::getValue).findFirst().orElse(new byte[0]);
            int status = answer.length == 0 ? 404 : 200;
            String range = request.getRequestHeaders().getFirst("Range");
            if (!KEY.equals(request.getRequestHeaders().getFirst("x-api-key"))) {
                status = 403;
            } else if (path.equals("/files/moved")) {
                request.getResponseHeaders().set("Location",
                        "http://localhost:" + elsewhere.getAddress().getPort() + "/moved");
                status = 302;
            } else if (range != null && status == 200) {
                String[] ends = range.substring("bytes=".length()).split("-");
                answer = Arrays.copyOfRange(answer, Integer.parseInt(ends[0]), Integer.parseInt(ends[1]) + 1);
                status = 206;
            }
            request.sendResponseHeaders(status, answer.length == 0 ? -1 : answer.length);
            request.getResponseBody().write(answer);
            request.close();
        });
        service.start();
        SourceKeys keys = new SourceKeys() {
            @Override
            public Optional<String> find(Source source) {
                return key;
            }

            @Override
            public void save(Source source, String key) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void delete(Source source) {
                throw new UnsupportedOperationException();
            }
        };
        ObjectMapper json = new ObjectMapper();
        curseForge = new CurseForge(json, keys, address.resolve("/v1/"),
                file -> file.toString().startsWith(address + "files/"));
        mods = new CurseForgeMods(curseForge);
        modpacks = new CurseForgeModpacks(curseForge, json);
    }

    @AfterEach
    void stop() {
        service.stop(0);
        elsewhere.stop(0);
    }

    private void answer(String path, String data) {
        answers.put("/v1/" + path, ("{\"data\": " + data + "}").getBytes(StandardCharsets.UTF_8));
    }

    private static String mod(int id, String name, String more) {
        return """
                {"id": %d, "name": "%s", "summary": "About it", "downloadCount": 12, "classId": 6, "logo": null,
                 "links": {"websiteUrl": "https://www.curseforge.com/minecraft/mc-mods/%d"}%s}"""
                .formatted(id, name, id, more);
    }

    /** @param type 1 for a release, 2 for a beta */
    private String file(int project, int id, int type, boolean mayBeDownloaded, String tags, String more) {
        return """
                {"id": %2$d, "modId": %1$d, "displayName": "Title %2$d", "fileName": "file-%2$d.jar", "releaseType": %3$d,
                 "isAvailable": true, "fileStatus": 4, "fileDate": "2026-12-10T10:00:00.12Z", "fileLength": 7,
                 "hashes": [{"value": "md5", "algo": 2}, {"value": "%4$s", "algo": 1}], "downloadUrl": %5$s,
                 "gameVersions": [%6$s], "isServerPack": false%7$s}""".formatted(project, id, type, SHA1,
                mayBeDownloaded ? "\"" + address + "files/" + id + "\"" : "null", tags, more);
    }

    private static void assertRefused(ErrorCode code, ThrowingCallable request) {
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(request).satisfies(problem -> {
            assertThat(problem.code()).isEqualTo(code);
            for (Throwable cause = problem; cause != null; cause = cause.getCause()) {
                assertThat(cause.toString()).doesNotContain(KEY);
            }
        });
    }

    @Test
    void aKeyIsCheckedByAskingForMinecraft() {
        answer("games/432", "{\"id\": 432}");
        key = Optional.empty();

        curseForge.check(KEY);

        assertRefused(ErrorCode.SOURCE_KEY_WRONG, () -> curseForge.check("another"));
        assertRefused(ErrorCode.SOURCE_NOT_CONNECTED, () -> mods.search(NEOFORGE, "", 0));
        assertThat(queries).hasSize(2);
        key = Optional.of("too old");
        assertRefused(ErrorCode.SOURCE_KEY_WRONG, () -> mods.search(NEOFORGE, "", 0));
        service.stop(0);
        assertRefused(ErrorCode.MODS_UNREACHABLE, () -> curseForge.check(KEY));
    }

    @Test
    void theKeyGoesNowhereElse() throws IOException {
        assertThat(curseForge.download(address + "files/moved")).hasContent("from elsewhere");

        assertThat(keysElsewhere).containsExactly("null");
        assertRefused(ErrorCode.DOWNLOAD_FAILED, () -> curseForge.download(address + "v1/games/432"));
        assertRefused(ErrorCode.DOWNLOAD_FAILED, () -> curseForge.download("http://10.0.0.1/secret"));
    }

    @Test
    void searchesForModsThatFitTheServer() {
        answer("mods/search", "[" + mod(100, "Maps", "") + "]");

        assertThat(mods.search(NEOFORGE, "a map", 20)).containsExactly(new Offer("curseforge:100", "Maps", "About it",
                Optional.empty(), 12, "https://www.curseforge.com/minecraft/mc-mods/100"));

        assertThat(queries.getFirst()).contains("gameId=432", "classId=6", "gameVersion=1.21.1", "modLoaderType=6",
                "index=20", "searchFilter=a+map");
        assertThat(mods.search(new Target(ServerKind.PAPER, "1.21.1"), "", 0)).isEmpty();
    }

    @Test
    void takesTheNewestFileAndSaysWhatItNeeds() throws IOException {
        answer("mods/100", mod(100, "Maps", ""));
        answer("mods/100/files", "[" + file(100, 9, 2, true, "\"1.21.1\"", "") + ","
                + file(100, 8, 1, true, "\"Client\", \"Server\"", """
                        , "dependencies": [{"modId": 200, "relationType": 3}, {"modId": 300, "relationType": 2},
                          {"modId": 400, "relationType": 5}]""") + ","
                + file(100, 7, 1, true, "", "") + ","
                + file(100, 10, 1, true, "", ", \"isEarlyAccessContent\": true") + "]");
        answer("mods/100/files/8/download-url", "\"" + address + "files/8\"");
        answers.put("/files/8", "the mod".getBytes(StandardCharsets.UTF_8));

        Release release = mods.newest(NEOFORGE, "curseforge:100").orElseThrow();

        assertThat(release).isEqualTo(new Release("curseforge:100", "curseforge:100:8", "Maps", "Title 8", Maturity.RELEASE,
                Instant.parse("2026-12-10T10:00:00.12Z"), Friends.NEED_IT, List.of("curseforge:200"),
                List.of("curseforge:400"), "https://www.curseforge.com/minecraft/mc-mods/100",
                new Jar("file-8.jar", "curseforge:100:8", SHA1, "", 7)));
        assertThat(mods.download(release.jar())).hasContent("the mod");
        assertThat(mods.newest(NEOFORGE, "curseforge:999")).isEmpty();
        assertThat(mods.newest(NEOFORGE, "curseforge:../games/432")).isEmpty();
    }

    @Test
    void whatOtherProgramsMayNotDownloadHasAPageInstead() {
        answer("mods/100", mod(100, "Maps", ""));
        answer("mods/100/files", "[" + file(100, 8, 1, false, "\"Client\"", "") + "]");

        Release release = mods.newest(NEOFORGE, "curseforge:100").orElseThrow();

        assertThat(release.isByHand()).isTrue();
        assertThat(release.page()).isEqualTo("https://www.curseforge.com/minecraft/mc-mods/100/files/8");
        assertThat(release.friends()).isEqualTo(Friends.ONLY_THEY_USE_IT);
        assertRefused(ErrorCode.DOWNLOAD_FAILED, () -> mods.download(release.jar()));
    }

    @Test
    void findsUpdatesForManyModsAtOnce() {
        answer("mods/files [7", "[" + file(100, 7, 1, true, "", "") + "," + file(200, 17, 2, true, "", "") + "]");
        String index = """
                {"gameVersion": "%s", "fileId": %d, "filename": "x", "releaseType": %d, "modLoader": %d}""";
        answer("mods", "[" + mod(100, "Maps", ", \"latestFilesIndexes\": [" + index.formatted("1.21.1", 9, 2, 6) + ","
                + index.formatted("1.21.1", 8, 1, 6) + "," + index.formatted("1.21.1", 11, 1, 1) + ","
                + index.formatted("1.20.1", 12, 1, 6) + "]") + ","
                + mod(200, "Library", ", \"latestFilesIndexes\": [" + index.formatted("1.21.1", 19, 2, 6) + "]") + "]");
        answer("mods/files [8,19]", "[" + file(100, 8, 1, true, "", "") + "," + file(200, 19, 2, true, "", "") + "]");
        answer("mods/files [19,8]", "[" + file(100, 8, 1, true, "", "") + "," + file(200, 19, 2, true, "", "") + "]");
        answer("mods/100/files/8/changelog", "\"<p>New:</p><ul><li>A &amp; B</li><li>C<br>D</li></ul><script>x</script>\"");

        Map<String, Release> fitting = mods.fitting(NEOFORGE, List.of(noted(100, 7), noted(200, 17)));

        assertThat(fitting).containsOnlyKeys("curseforge:100", "curseforge:200");
        assertThat(fitting.get("curseforge:100").id()).isEqualTo("curseforge:100:8");
        assertThat(fitting.get("curseforge:200").id()).isEqualTo("curseforge:200:19");
        assertThat(mods.news("curseforge:100:8")).isEqualTo("New:\n\n- A & B\n- C\nD\nx");
    }

    private static Release noted(int project, int file) {
        return new Release("curseforge:" + project, "curseforge:" + project + ":" + file, "", "", Maturity.RELEASE,
                Instant.EPOCH, Friends.NEED_IT, List.of(), List.of(), "", new Jar("", "", "", "", 0));
    }

    @Test
    void onlyOffersModpacksThatAServerCanHave() {
        String index = ", \"mainFileId\": 7, \"latestFilesIndexes\": [{\"gameVersion\": \"%s\", \"fileId\": 7, \"modLoader\": %s}]";
        answer("categories", "[{\"id\": 4, \"slug\": \"magic\"}, {\"id\": 5, \"slug\": \"tech\"}]");
        answer("mods/search categoryId=5", "[" + mod(1, "One", index.formatted("1.21.1", "6")) + ","
                + mod(2, "Quilt", index.formatted("1.21.1", "5")) + ","
                + mod(3, "Old", index.formatted("1.2.5", "1")) + ","
                + mod(4, "Not for others", index.formatted("1.21.1", "6") + ", \"allowModDistribution\": false") + ","
                + mod(5, "Two", index.formatted("1.12.2", "null") + ", \"allowModDistribution\": null") + "]");

        assertThat(modpacks.search(Topic.MACHINES, List.of("1.21.1", "1.12.2"), "", 0)).containsExactly(
                new ModpackOffer(Source.CURSEFORGE, "1", "One", "About it", Optional.of("1.21.1"), OptionalInt.empty(), 12,
                        "https://www.curseforge.com/minecraft/mc-mods/1"),
                new ModpackOffer(Source.CURSEFORGE, "5", "Two", "About it", Optional.of("1.12.2"), OptionalInt.empty(), 12,
                        "https://www.curseforge.com/minecraft/mc-mods/5"));
        assertThat(modpacks.search(Topic.MACHINES, List.of("1.21.1", "1.12.2"), "", 1)).extracting(ModpackOffer::name)
                .containsExactly("Two");
    }

    @Test
    void readsWhatAModpackIsMadeOf() throws IOException {
        byte[] modpack = zip("""
                {"minecraft": {"version": "1.21.1", "modLoaders": [{"id": "neoforge-21.1.77", "primary": true}]},
                 "name": "Better Game", "version": "2.4.1", "overrides": "changes", "files": [
                  {"projectID": 100, "fileID": 8, "required": true}, {"projectID": 200, "fileID": 18, "required": true},
                  {"projectID": 300, "fileID": 28, "required": true}, {"projectID": 400, "fileID": 38, "required": true}]}""");
        answers.put("/files/77", modpack);
        answer("mods/1/files", "[" + file(1, 77, 1, true, "\"1.21.1\", \"NeoForge\"", "")
                .replace("Title 77", "Better Game 1.21.1 - v2.4.1.zip").replace("Length\": 7", "Length\": " + modpack.length)
                + "," + file(1, 78, 1, true, "\"1.21.1\"", ", \"isServerPack\": true").replace("\"isServerPack\": false, ", "")
                + "]");
        answer("mods/files", "[" + file(100, 8, 1, true, "\"Client\", \"Server\"", "") + ","
                + file(200, 18, 1, false, "", "") + "," + file(300, 28, 1, true, "", "") + "]");
        answer("mods", "[" + mod(100, "Maps", "") + "," + mod(200, "Library", "") + ","
                + mod(300, "Textures", "").replace("\"classId\": 6", "\"classId\": 12") + "]");

        ModpackRelease release = modpacks.releases("1").getFirst();
        ModpackContent content = modpacks.look(release);

        assertThat(release.number()).isEqualTo("2.4.1");
        assertThat(release.kind()).isEqualTo(ServerKind.NEOFORGE);
        assertThat(release.checksum()).isEqualTo(SHA1);
        assertThat(content.name()).isEqualTo("Better Game");
        assertThat(content.number()).isEqualTo("2.4.1");
        assertThat(content.build()).isEqualTo("21.1.77");
        assertThat(content.folders()).containsExactly("changes");
        assertThat(content.items()).containsExactly(
                new Item("mods/file-8.jar", SHA1, 7, Optional.of(address + "files/8"),
                        "https://www.curseforge.com/minecraft/mc-mods/100/files/8", true),
                new Item("mods/file-18.jar", SHA1, 7, Optional.empty(),
                        "https://www.curseforge.com/minecraft/mc-mods/200/files/18", true),
                new Item("resourcepacks/file-28.jar", SHA1, 7, Optional.of(address + "files/28"),
                        "https://www.curseforge.com/minecraft/mc-mods/300/files/28", false));
        assertThat(content.missing()).extracting(Item::path).containsExactly("mods/file-18.jar");
        assertThat(modpacks.releases("../games")).isEmpty();
    }

    private static byte[] zip(String manifest) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(manifest.getBytes(StandardCharsets.UTF_8));
        }
        return bytes.toByteArray();
    }
}
