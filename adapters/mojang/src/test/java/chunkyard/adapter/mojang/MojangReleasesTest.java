package chunkyard.adapter.mojang;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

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
    private byte[] program;

    @BeforeEach
    void start() throws IOException {
        mojang = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        address = URI.create("http://localhost:" + mojang.getAddress().getPort());
        program = zip(Map.of("a.class", "x".repeat(200_000), "version.json", "{\"id\": \"26.4\", \"protocol_version\": 778}"));
        byte[] old = zip(Map.of("a.class", "x"));
        Map<String, String> answers = Map.of(
                "/list", """
                        {"latest": {"release": "26.4.1"}, "versions": [
                          {"id": "26.5-snapshot-1", "type": "snapshot", "url": "%1$s/none"},
                          {"id": "26.4.1", "type": "release", "url": "%1$s/26.4.1"},
                          {"id": "26.4.1-rc-1", "type": "snapshot", "url": "%1$s/none"},
                          {"id": "26.4", "type": "release", "url": "%1$s/26.4"},
                          {"id": "1.13.2", "type": "release", "url": "%1$s/1.13.2"},
                          {"id": "1.12.2", "type": "release", "url": "%1$s/1.12.2"},
                          {"id": "b1.7.3", "type": "old_beta", "url": "%1$s/none"}]}
                        """.formatted(address),
                "/26.4.1", """
                        {"javaVersion": {"component": "java-runtime-epsilon", "majorVersion": 25}, "downloads":
                          {"server": {"sha1": "20079a", "size": 64187408, "url": "%s/server.jar"}}}
                        """.formatted(address),
                "/26.4", details("zip.jar", program.length),
                "/1.13.2", details("old.jar", old.length),
                "/1.12.2", """
                        {"downloads": {"server": {"sha1": "886945", "size": 30222121, "url": "%s/gone.jar"}}}
                        """.formatted(address),
                "/server.jar", "the program");
        parts("/zip.jar", program);
        parts("/old.jar", old);
        mojang.createContext("/", request -> {
            byte[] answer = answers.getOrDefault(request.getRequestURI().getPath(), "").getBytes(StandardCharsets.UTF_8);
            request.sendResponseHeaders(answer.length == 0 ? 404 : 200, answer.length == 0 ? -1 : answer.length);
            request.getResponseBody().write(answer);
            request.close();
        });
        mojang.start();
        releases = new MojangReleases(new ObjectMapper(), address.resolve("/list"));
    }

    private String details(String file, int size) {
        return """
                {"downloads": {"server": {"sha1": "00", "size": %d, "url": "%s/%s"}}}""".formatted(size, address, file);
    }

    private static byte[] zip(Map<String, String> files) throws IOException {
        var zipped = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(zipped)) {
            for (var file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        return zipped.toByteArray();
    }

    /** Only answers whoever asks for a part, because nobody should download all of it for this. */
    private void parts(String path, byte[] content) {
        mojang.createContext(path, request -> {
            String[] range = request.getRequestHeaders().getFirst("Range").replace("bytes=", "").split("-");
            byte[] part = Arrays.copyOfRange(content, Integer.parseInt(range[0]), Integer.parseInt(range[1]) + 1);
            request.sendResponseHeaders(206, part.length);
            request.getResponseBody().write(part);
            request.close();
        });
    }

    @AfterEach
    void stop() {
        mojang.stop(0);
    }

    @Test
    void knowsTheFinishedVersions() {
        assertThat(releases.versions()).containsExactly("26.4.1", "26.4", "1.13.2", "1.12.2");
        assertThat(releases.unfinished()).containsExactly("26.5-snapshot-1");
    }

    @Test
    void knowsWhatAServerNeeds() throws IOException {
        ServerProgram program = releases.program("26.4.1");

        assertThat(program).isEqualTo(new ServerProgram(address + "/server.jar", "20079a", 64187408, 25));
        try (var download = releases.download(program)) {
            assertThat(download).hasContent("the program");
        }
        assertThat(releases.program("1.12.2").java()).isEqualTo(8);
        assertRefused(ErrorCode.VERSION_UNKNOWN, () -> releases.program("b1.7.3"));
        assertRefused(ErrorCode.DOWNLOAD_FAILED, () -> releases.download(releases.program("1.12.2")));
    }

    @Test
    void knowsWhichVersionsUnderstandEachOther() {
        assertThat(releases.protocol("26.4")).hasValue(778);
        assertThat(releases.protocol("1.13.2")).isEmpty();
        assertRefused(ErrorCode.MINECRAFT_UNREACHABLE, () -> releases.protocol("1.12.2"));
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
