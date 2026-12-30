package chunkyard.adapter.papermc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.ServerSoftware.Build;
import chunkyard.core.server.port.ServerSoftware.Part;
import tools.jackson.databind.ObjectMapper;

/** Answers are cut down from what PaperMC really sends. */
class PaperBuildsTest {

    private HttpServer papermc;
    private URI address;
    private PaperBuilds builds;
    private final Map<String, String> answers = new HashMap<>();
    /** Who asked, for every request. */
    private final List<String> names = new CopyOnWriteArrayList<>();

    @BeforeEach
    void start() throws IOException {
        papermc = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        address = URI.create("http://localhost:" + papermc.getAddress().getPort() + "/");
        answers.put("first page", """
                {"data": {"project": {"versions": {"pageInfo": {"hasNextPage": true, "endCursor": "abc"}, "edges": [
                  {"node": {"key": "26.4.1", "builds": {"edges": [{"node": {"channel": "BETA"}}]}}},
                  {"node": {"key": "26.4-rc-1", "builds": {"edges": []}}},
                  {"node": {"key": "26.3", "builds": {"edges": [{"node": {"channel": "STABLE"}}]}}}]}}}}""");
        answers.put("second page", """
                {"data": {"project": {"versions": {"pageInfo": {"hasNextPage": false, "endCursor": null}, "edges": [
                  {"node": {"key": "1.12.2", "builds": {"edges": [{"node": {"channel": "STABLE"}}]}}}]}}}}""");
        answers.put("/v3/projects/paper/versions/26.3/builds", """
                [{"id": 279, "channel": "ALPHA"},
                 {"id": 278, "channel": "STABLE", "downloads": {"server:default": {"name": "paper-26.3-278.jar",
                   "checksums": {"sha256": "4f24"}, "size": 55330203, "url": "%spaper.jar"}}}]""".formatted(address));
        answers.put("/v3/projects/paper/versions/26.4.1/builds", """
                [{"id": 94, "channel": "BETA", "downloads": {"server:default": {"name": "paper-26.4.1-94.jar",
                   "checksums": {"sha256": "5a31"}, "size": 55400000, "url": "%spaper.jar"}}},
                 {"id": 93, "channel": "BETA"}]""".formatted(address));
        answers.put("/paper.jar", "the program");
        papermc.createContext("/", request -> {
            names.add(request.getRequestHeaders().getFirst("User-Agent"));
            String path = request.getRequestURI().getPath();
            String asked = new String(request.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String key = !path.equals("/graphql") ? path : asked.contains("\"after\":\"abc\"") ? "second page" : "first page";
            byte[] answer = answers.getOrDefault(key, "").getBytes(StandardCharsets.UTF_8);
            request.sendResponseHeaders(answer.length == 0 ? 503 : 200, answer.length == 0 ? -1 : answer.length);
            request.getResponseBody().write(answer);
            request.close();
        });
        papermc.start();
        builds = new PaperBuilds(new ObjectMapper(), address);
    }

    @AfterEach
    void stop() {
        papermc.stop(0);
    }

    @Test
    void knowsWhichVersionsHaveAStableBuild() {
        assertThat(builds.versions()).containsExactlyInAnyOrder("26.3", "1.12.2");
        assertThat(builds.unfinished()).containsExactly("26.4.1");
    }

    @Test
    void takesAnUnfinishedBuildIfThereIsNoOther() {
        assertThat(builds.newest("26.4.1").name()).isEqualTo("94");
    }

    @Test
    void takesTheNewestStableBuild() throws IOException {
        Build build = builds.newest("26.3");

        assertThat(build).isEqualTo(new Build("278", "cache/mojang_26.3.jar",
                List.of(new Part("server.jar", address + "paper.jar", "4f24", 55330203)), List.of()));
        try (var download = builds.download(build.parts().getFirst())) {
            assertThat(download).hasContent("the program");
        }
    }

    @Test
    void alwaysSaysWhereItsMakersCanBeReached() throws IOException {
        builds.versions();
        builds.download(builds.newest("26.3").parts().getFirst()).close();

        assertThat(names).hasSize(4).containsOnly("Chunkyard (https://github.com/Rfaria06/chunkyard)");
    }

    @Test
    void saysSoIfNobodyAnswers() {
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(() -> builds.newest("26.4"))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.SOFTWARE_UNREACHABLE);
        answers.clear();
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(builds::versions)
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.SOFTWARE_UNREACHABLE);
    }
}
