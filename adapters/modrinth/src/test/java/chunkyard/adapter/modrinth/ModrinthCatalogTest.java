package chunkyard.adapter.modrinth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.Friends;
import chunkyard.core.mod.Maturity;
import chunkyard.core.mod.Offer;
import chunkyard.core.mod.Release;
import chunkyard.core.mod.Release.Jar;
import chunkyard.core.mod.port.ModCatalog.Target;
import chunkyard.core.server.ServerKind;
import tools.jackson.databind.ObjectMapper;

/** Answers are cut down from what Modrinth really sends. */
class ModrinthCatalogTest {

    private static final Target FABRIC = new Target(ServerKind.FABRIC, "26.3");
    private static final Target PAPER = new Target(ServerKind.PAPER, "26.3");
    private static final String FABRIC_API = "P7dR8mSH";

    private HttpServer modrinth;
    private URI address;
    private ModrinthCatalog catalog;
    /** By path, or by path and what the question has to contain. */
    private final Map<String, String> answers = new HashMap<>();
    private String lastQuery;

    @BeforeEach
    void start() throws IOException {
        modrinth = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        address = URI.create("http://localhost:" + modrinth.getAddress().getPort() + "/");
        modrinth.createContext("/", request -> {
            String path = request.getRequestURI().getPath();
            lastQuery = request.getRequestURI().getQuery();
            String asked = new String(request.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] answer = answers.entrySet().stream()
                    .filter(entry -> entry.getKey().split(" ")[0].equals(path))
                    .filter(entry -> !entry.getKey().contains(" ") || asked.contains(entry.getKey().split(" ")[1]))
                    .map(Map.Entry::getValue).findFirst().orElse("").getBytes(StandardCharsets.UTF_8);
            request.sendResponseHeaders(answer.length == 0 ? 404 : 200, answer.length == 0 ? -1 : answer.length);
            request.getResponseBody().write(answer);
            request.close();
        });
        modrinth.start();
        catalog = new ModrinthCatalog(new ObjectMapper(), address, address.resolve("/files/"));
        answers.put("/project/maps", project("maps", "Maps", "required"));
        answers.put("/project/voice", project("voice", "Voice chat", "optional"));
    }

    @AfterEach
    void stop() {
        modrinth.stop(0);
    }

    private String project(String id, String title, String clientSide) {
        return """
                {"id": "%s", "slug": "a-slug", "title": "%s", "client_side": "%s", "icon_url": "%sfiles/%s.png"}"""
                .formatted(id, title, clientSide, address, id);
    }

    private String version(String project, String id, String type, String day, String loader, String environment,
            String dependencies) {
        return """
                {"id": "%2$s", "project_id": "%1$s", "name": "A name", "version_number": "1.%2$s", "version_type": "%3$s",
                 "date_published": "2026-12-%4$sT10:00:00.123456Z", "loaders": ["%5$s"], "environment": "%6$s",
                 "dependencies": [%7$s], "files": [
                   {"filename": "sources.zip", "url": "x", "primary": false, "size": 1, "hashes": {"sha1": "0", "sha512": "0"}},
                   {"filename": "%1$s.jar", "url": "%8$sfiles/%2$s.jar", "primary": true, "size": 7,
                    "hashes": {"sha1": "sha1-of-%2$s", "sha512": "sha512-of-%2$s"}}]}"""
                .formatted(project, id, type, day, loader, environment, dependencies, address);
    }

    @Test
    void searchesForWhatFitsTheServer() {
        answers.put("/search", """
                {"hits": [{"project_id": "maps", "title": "Maps", "description": "Shows a map", "downloads": 12,
                  "client_side": "required", "environment": ["client_and_server", "unknown"]},
                 {"project_id": "voice", "title": "Voice chat", "description": "Talk", "downloads": 3,
                  "client_side": "unsupported", "environment": []}]}""");

        assertThat(catalog.search(FABRIC, "a map", 20)).containsExactly(
                new Offer("maps", "Maps", "Shows a map", Optional.of(Friends.NEED_IT), 12,
                        "https://modrinth.com/project/maps"),
                new Offer("voice", "Voice chat", "Talk", Optional.of(Friends.NOTHING), 3,
                        "https://modrinth.com/project/voice"));
        assertThat(lastQuery).contains("query=a+map", "offset=20", "[\"categories:fabric\"]", "[\"versions:26.3\"]")
                .doesNotContain("library");
        assertThat(catalog.search(PAPER, "", 0).getFirst().friends()).contains(Friends.CAN_ADD_IT);
        assertThat(lastQuery).contains("index=downloads", "[\"all_project_types:plugin\"]", "categories!=library",
                "[\"categories:paper\",\"categories:spigot\",\"categories:bukkit\"]");
    }

    @Test
    void takesTheNewestReleaseWithEverythingItNeeds() {
        answers.put("/project/maps/version", "["
                + version("maps", "3", "beta", "20", "fabric", "client_and_server", "") + ","
                + version("maps", "2", "release", "10", "fabric", "client_and_server", """
                        {"project_id": "library", "dependency_type": "required"},
                        {"project_id": "library", "dependency_type": "required"},
                        {"project_id": "other", "dependency_type": "incompatible"},
                        {"project_id": null, "file_name": "x.jar", "dependency_type": "required"}""") + ","
                + version("maps", "1", "release", "05", "fabric", "client_and_server", "") + "]");

        assertThat(catalog.newest(FABRIC, "maps")).contains(new Release("maps", "2", "Maps", "1.2", Maturity.RELEASE,
                Instant.parse("2026-12-10T10:00:00.123456Z"), Friends.NEED_IT, List.of("library", FABRIC_API),
                List.of("other"), "https://modrinth.com/project/maps",
                new Jar("maps.jar", address + "files/2.jar", "sha1-of-2", "sha512-of-2", 7)));
        assertThat(catalog.newest(FABRIC, "made-up")).isEmpty();
    }

    @Test
    void prefersWhatIsMadeForPaperAndTakesABetaIfThereIsNothingElse() {
        answers.put("/project/voice/version", "["
                + version("voice", "4", "release", "21", "spigot", "unknown", "") + ","
                + version("voice", "3", "beta", "20", "paper", "client_and_server", "") + "]");

        Release release = catalog.newest(PAPER, "voice").orElseThrow();

        assertThat(release.id()).isEqualTo("3");
        assertThat(release.maturity()).isEqualTo(Maturity.BETA);
        assertThat(release.friends()).isEqualTo(Friends.CAN_ADD_IT);
        assertThat(release.needs()).isEmpty();
    }

    @Test
    void respectsAModThatCanDoWithoutFabricApi() {
        answers.put("/project/maps/version", "[" + version("maps", "1", "release", "05", "fabric", "server_only", """
                {"project_id": "P7dR8mSH", "dependency_type": "optional"}""") + "]");

        Release release = catalog.newest(FABRIC, "maps").orElseThrow();

        assertThat(release.needs()).isEmpty();
        assertThat(release.friends()).isEqualTo(Friends.NOTHING);
    }

    @Test
    void recognisesFilesAndFindsWhatFits() {
        answers.put("/version_files", "{\"sha1-of-1\": " + version("maps", "1", "release", "05", "fabric", "unknown", "")
                + ", \"sha1-of-9\": " + version("voice", "9", "beta", "05", "paper", "unknown", "") + "}");
        answers.put("/projects", "[" + project("maps", "Maps", "required") + "]");

        Map<String, Release> known = catalog.recognise(ServerKind.FABRIC,
                List.of("sha1-of-1", "sha1-of-9", "own work"));

        assertThat(known).containsOnlyKeys("sha1-of-1", "sha1-of-9");
        assertThat(known.get("sha1-of-1").name()).isEqualTo("Maps");
        assertThat(known.get("sha1-of-1").friends()).isEqualTo(Friends.NEED_IT);
        assertThat(known.get("sha1-of-9").friends()).isEqualTo(Friends.CAN_ADD_IT);
        assertThat(catalog.recognise(ServerKind.PAPER, List.of("sha1-of-9")).get("sha1-of-9").friends())
                .isEqualTo(Friends.NOTHING);

        answers.put("/version_files/update \"release\"]", "{\"sha1-of-1\": "
                + version("maps", "2", "release", "10", "fabric", "unknown", "") + "}");
        assertThat(catalog.fitting(FABRIC, List.of(known.get("sha1-of-1")))).hasEntrySatisfying("maps",
                newer -> assertThat(newer.id()).isEqualTo("2"));
        answers.put("/version_files/update \"release\"]", "{}");
        assertThat(catalog.fitting(FABRIC, List.of(known.get("sha1-of-1")))).isEmpty();
    }

    @Test
    void looksForPluginsLoaderByLoader() {
        answers.put("/version_files", "{\"sha1-of-9\": " + version("voice", "9", "beta", "05", "spigot", "unknown", "") + "}");
        Release known = catalog.recognise(ServerKind.PAPER, List.of("sha1-of-9")).get("sha1-of-9");
        answers.put("/version_files/update [\"paper\"]", "{}");
        answers.put("/version_files/update [\"spigot\"]", "{\"sha1-of-9\": "
                + version("voice", "10", "beta", "10", "spigot", "unknown", "") + "}");

        assertThat(catalog.fitting(PAPER, List.of(known)).get("voice").id()).isEqualTo("10");
    }

    @Test
    void onlyDownloadsFromModrinth() throws IOException {
        answers.put("/files/2.jar", "the mod");
        answers.put("/elsewhere/2.jar", "something else");

        try (var download = catalog.download(new Jar("2.jar", address + "files/2.jar", "", "", 7))) {
            assertThat(download).hasContent("the mod");
        }
        assertThatExceptionOfType(ChunkyardException.class)
                .isThrownBy(() -> catalog.download(new Jar("2.jar", address + "elsewhere/2.jar", "", "", 7)))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.DOWNLOAD_FAILED);
        answers.put("/files/maps.png", "a picture");
        assertThat(catalog.picture("maps")).contains("a picture".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void saysSoIfModrinthDoesNotAnswer() {
        modrinth.stop(0);

        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(() -> catalog.search(FABRIC, "maps", 0))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.MODS_UNREACHABLE);
    }
}
