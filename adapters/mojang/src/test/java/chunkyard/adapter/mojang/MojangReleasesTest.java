package chunkyard.adapter.mojang;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.MinecraftReleases.ServerProgram;
import tools.jackson.databind.ObjectMapper;

/** Answers are cut down from what Mojang really sends. */
class MojangReleasesTest {

    private HttpServer mojang;
    private URI address;
    private MojangReleases releases;

    @BeforeEach
    void start() throws IOException {
        mojang = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        address = URI.create("http://localhost:" + mojang.getAddress().getPort());
        Map<String, String> answers = Map.of(
                "/list", """
                        {"latest": {"release": "26.4.1"}, "versions": [
                          {"id": "26.5-snapshot-1", "type": "snapshot", "url": "%1$s/none"},
                          {"id": "26.4.1", "type": "release", "url": "%1$s/26.4.1"},
                          {"id": "1.12.2", "type": "release", "url": "%1$s/1.12.2"},
                          {"id": "b1.7.3", "type": "old_beta", "url": "%1$s/none"}]}
                        """.formatted(address),
                "/26.4.1", """
                        {"javaVersion": {"component": "java-runtime-epsilon", "majorVersion": 25}, "downloads":
                          {"server": {"sha1": "20079a", "size": 64187408, "url": "%s/server.jar"}}}
                        """.formatted(address),
                "/1.12.2", """
                        {"downloads": {"server": {"sha1": "886945", "size": 30222121, "url": "%s/gone.jar"}}}
                        """.formatted(address),
                "/server.jar", "the program");
        mojang.createContext("/", request -> {
            byte[] answer = answers.getOrDefault(request.getRequestURI().getPath(), "").getBytes(StandardCharsets.UTF_8);
            request.sendResponseHeaders(answer.length == 0 ? 404 : 200, answer.length == 0 ? -1 : answer.length);
            request.getResponseBody().write(answer);
            request.close();
        });
        mojang.start();
        releases = new MojangReleases(new ObjectMapper(), address.resolve("/list"));
    }

    @AfterEach
    void stop() {
        mojang.stop(0);
    }

    @Test
    void knowsTheFinishedVersions() {
        assertThat(releases.versions()).containsExactly("26.4.1", "1.12.2");
    }

    @Test
    void knowsWhatAServerNeeds() throws IOException {
        ServerProgram program = releases.program("26.4.1");

        assertThat(program).isEqualTo(new ServerProgram(address + "/server.jar", "20079a", 64187408, 25));
        try (var download = releases.download(program)) {
            assertThat(download).hasContent("the program");
        }
        assertThat(releases.program("1.12.2").java()).isEqualTo(8);
        assertRefused(ErrorCode.VERSION_UNKNOWN, () -> releases.program("26.5-snapshot-1"));
        assertRefused(ErrorCode.DOWNLOAD_FAILED, () -> releases.download(releases.program("1.12.2")));
    }

    @Test
    void saysSoWhenMojangCannotBeReached() {
        mojang.stop(0);

        assertRefused(ErrorCode.MINECRAFT_UNREACHABLE, releases::versions);
    }

    private static void assertRefused(ErrorCode code, ThrowingCallable request) {
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(request)
                .extracting(ChunkyardException::code).isEqualTo(code);
    }
}
