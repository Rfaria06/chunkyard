package chunkyard.adapter.modrinth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.Maturity;
import chunkyard.core.mod.ModpackContent;
import chunkyard.core.mod.ModpackContent.Item;
import chunkyard.core.mod.ModpackOffer;
import chunkyard.core.mod.ModpackRelease;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.Topic;
import chunkyard.core.server.ServerKind;
import tools.jackson.databind.ObjectMapper;

/** Answers are cut down from what Modrinth really sends. */
class ModrinthModpacksTest {

    private HttpServer modrinth;
    private URI address;
    private ModrinthModpacks modpacks;
    private final Map<String, byte[]> answers = new HashMap<>();
    private final Map<String, String> queries = new HashMap<>();

    @BeforeEach
    void start() throws IOException {
        modrinth = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        address = URI.create("http://localhost:" + modrinth.getAddress().getPort() + "/");
        modrinth.createContext("/", request -> {
            String path = request.getRequestURI().getPath();
            queries.put(path, request.getRequestURI().getQuery());
            byte[] answer = answers.getOrDefault(path, new byte[0]);
            int status = answer.length == 0 ? 404 : 200;
            String range = request.getRequestHeaders().getFirst("Range");
            if (range != null && status == 200) {
                String[] ends = range.substring("bytes=".length()).split("-");
                answer = Arrays.copyOfRange(answer, Integer.parseInt(ends[0]), Integer.parseInt(ends[1]) + 1);
                status = 206;
            }
            request.sendResponseHeaders(status, answer.length == 0 ? -1 : answer.length);
            request.getResponseBody().write(answer);
            request.close();
        });
        modrinth.start();
        ObjectMapper json = new ObjectMapper();
        modpacks = new ModrinthModpacks(json, new ModrinthCatalog(json, address, address.resolve("/files/")), address,
                address.resolve("/files/"));
    }

    @AfterEach
    void stop() {
        modrinth.stop(0);
    }

    private void answer(String path, String content) {
        answers.put(path, content.getBytes(StandardCharsets.UTF_8));
    }

    private String version(String id, String type, String loaders, String minecraft, String file, long size) {
        return """
                {"id": "%s", "project_id": "sky", "version_number": "1.%1$s", "version_type": "%s", "loaders": [%s],
                 "date_published": "2026-12-10T10:00:00Z", "game_versions": [%s], "dependencies": [{}, {}, {}], "files": [
                   {"filename": "readme.txt", "url": "x", "size": 1, "hashes": {"sha512": "0"}},
                   {"filename": "%s", "url": "%sfiles/%1$s", "size": %d, "hashes": {"sha512": "sha512-of-%1$s"}}]}"""
                .formatted(id, type, loaders, minecraft, file, address, size);
    }

    @Test
    void searchesForWhatAServerCanHaveAndSaysHowLargeItIs() {
        answer("/search", """
                {"hits": [{"project_id": "sky", "title": "Skyforge", "description": "Islands", "downloads": 12,
                   "latest_version": "7"},
                  {"project_id": "odd", "title": "Odd", "description": "No version", "downloads": 3}]}""");
        answer("/versions", "[" + version("7", "release", "\"fabric\"", "\"26.2\", \"26.3\", \"26w14a\"", "a.mrpack", 1) + "]");

        assertThat(modpacks.search(Topic.MACHINES, List.of("26.3", "26.2"), "sky", 20)).containsExactly(
                new ModpackOffer(Source.MODRINTH, "sky", "Skyforge", "Islands", Optional.of("26.3"), OptionalInt.of(3), 12,
                        "https://modrinth.com/modpack/sky"),
                new ModpackOffer(Source.MODRINTH, "odd", "Odd", "No version", Optional.empty(), OptionalInt.empty(), 3,
                        "https://modrinth.com/modpack/odd"));
        assertThat(queries.get("/search")).contains("query=sky", "offset=20", "index=relevance",
                "[\"project_type:modpack\"]", "[\"categories:fabric\",\"categories:forge\",\"categories:neoforge\"]",
                "[\"versions:26.3\",\"versions:26.2\"]", "[\"server_side!=unsupported\"]", "[\"categories:technology\"]");
        assertThat(queries.get("/versions")).contains("ids=[\"7\"]");
    }

    @Test
    void onlyKnowsVersionsThatAServerCanHave() {
        answer("/project/sky/version", "["
                + version("3", "beta", "\"neoforge\"", "\"26.3\"", "sky.mrpack", 70) + ","
                + version("2", "release", "\"quilt\"", "\"26.3\"", "sky.mrpack", 70) + ","
                + version("1", "release", "\"neoforge\"", "\"26.3\"", "sky.zip", 70) + "]");

        List<ModpackRelease> releases = modpacks.releases("sky");

        assertThat(releases).hasSize(1);
        ModpackRelease release = releases.getFirst();
        assertThat(release.id()).isEqualTo("3");
        assertThat(release.kind()).isEqualTo(ServerKind.NEOFORGE);
        assertThat(release.maturity()).isEqualTo(Maturity.BETA);
        assertThat(release.checksum()).isEqualTo("sha512-of-3");
        assertThat(release.page()).isEqualTo("https://modrinth.com/modpack/sky/version/3");
        assertThat(modpacks.releases("made-up")).isEmpty();
    }

    @Test
    void readsTheListOfModsWithoutDownloadingEverything() throws IOException {
        byte[] modpack = zip("""
                {"name": "26.3", "versionId": "ignored", "dependencies": {"minecraft": "26.3", "neoforge": "26.3.0.7"},
                 "files": [
                  {"path": "mods/maps.jar", "hashes": {"sha1": "aa", "sha512": "a"}, "fileSize": 7,
                   "env": {"client": "required", "server": "required"}, "downloads": ["%1$sfiles/maps.jar"]},
                  {"path": "mods/shader.jar", "hashes": {"sha1": "bb", "sha512": "b"}, "fileSize": 8,
                   "env": {"client": "required", "server": "unsupported"},
                   "downloads": ["https://github.com/a/b/shader.jar"]},
                  {"path": "mods/odd.jar", "hashes": {"sha1": "cc", "sha512": "c"}, "fileSize": 9,
                   "downloads": ["http://10.0.0.1/secret", "https://example.com/odd.jar"]}]}""".formatted(address));
        answers.put("/files/3", modpack);
        answers.put("/files/maps.jar", "the mod".getBytes(StandardCharsets.UTF_8));
        answer("/project/sky", "{\"title\": \"Skyforge\", \"client_side\": \"required\"}");
        answer("/project/sky/version", "["
                + version("3", "release", "\"neoforge\"", "\"26.3\"", "sky.mrpack", modpack.length) + "]");
        ModpackRelease release = modpacks.releases("sky").getFirst();

        ModpackContent content = modpacks.look(release);

        assertThat(content.name()).isEqualTo("Skyforge");
        assertThat(content.number()).isEqualTo("1.3");
        assertThat(content.kind()).isEqualTo(ServerKind.NEOFORGE);
        assertThat(content.build()).isEqualTo("26.3.0.7");
        assertThat(content.items()).containsExactly(
                new Item("mods/maps.jar", "aa", 7, Optional.of(address + "files/maps.jar"), "", true),
                new Item("mods/shader.jar", "bb", 8, Optional.of("https://github.com/a/b/shader.jar"),
                        "https://github.com/a/b/shader.jar", false),
                // Whoever makes a modpack does not decide what Chunkyard asks for in its own network.
                new Item("mods/odd.jar", "cc", 9, Optional.empty(), "https://example.com/odd.jar", true));
        assertThat(content.missing()).extracting(Item::path).containsExactly("mods/odd.jar");
        try (var download = modpacks.download(content.items().getFirst())) {
            assertThat(download).hasContent("the mod");
        }
        assertThatExceptionOfType(ChunkyardException.class)
                .isThrownBy(() -> modpacks.download(content.items().getLast()))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.DOWNLOAD_FAILED);
    }

    @Test
    void saysSoIfAModpackIsForSomethingElse() throws IOException {
        byte[] modpack = zip("""
                {"name": "Skyforge", "dependencies": {"minecraft": "26.3", "quilt-loader": "1"}, "files": []}""");
        answers.put("/files/3", modpack);
        answer("/project/sky/version", "["
                + version("3", "release", "\"fabric\"", "\"26.3\"", "sky.mrpack", modpack.length) + "]");
        ModpackRelease release = modpacks.releases("sky").getFirst();

        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(() -> modpacks.look(release))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.MODPACK_IMPOSSIBLE);
    }

    private static byte[] zip(String index) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("overrides/config/a.toml"));
            zip.write(1);
            zip.putNextEntry(new ZipEntry("modrinth.index.json"));
            zip.write(index.getBytes(StandardCharsets.UTF_8));
        }
        return bytes.toByteArray();
    }
}
