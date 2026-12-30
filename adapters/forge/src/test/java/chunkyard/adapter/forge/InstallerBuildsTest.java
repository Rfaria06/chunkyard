package chunkyard.adapter.forge;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.sun.net.httpserver.HttpServer;

import chunkyard.core.server.port.ServerSoftware.Build;
import chunkyard.core.server.port.ServerSoftware.Installer;
import chunkyard.core.server.port.ServerSoftware.Part;
import tools.jackson.databind.ObjectMapper;

/** Answers are cut down from what Forge and NeoForge really send. */
class InstallerBuildsTest {

    private static final String SHA256 = "d0c5a082e07410aaff9de7ab196aa6b4236002870f9ba3ad5c1260fcce5110ad";

    private HttpServer repository;
    private URI address;
    private final Map<String, byte[]> answers = new HashMap<>();
    private NeoForgeBuilds neoForge;
    private ForgeBuilds forge;

    @BeforeEach
    void start() throws IOException {
        repository = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        address = URI.create("http://localhost:" + repository.getAddress().getPort() + "/");
        repository.createContext("/", request -> {
            byte[] answer = answers.get(request.getRequestURI().getPath());
            String range = request.getRequestHeaders().getFirst("Range");
            if (answer == null) {
                request.sendResponseHeaders(404, -1);
            } else if (request.getRequestMethod().equals("HEAD")) {
                request.getResponseHeaders().set("Content-Length", String.valueOf(answer.length));
                request.sendResponseHeaders(200, -1);
            } else if (range != null) {
                String[] ends = range.substring("bytes=".length()).split("-");
                byte[] part = Arrays.copyOfRange(answer, Integer.parseInt(ends[0]), Integer.parseInt(ends[1]) + 1);
                request.sendResponseHeaders(206, part.length);
                request.getResponseBody().write(part);
            } else {
                request.sendResponseHeaders(200, answer.length);
                request.getResponseBody().write(answer);
            }
            request.close();
        });
        repository.start();
        neoForge = new NeoForgeBuilds(new ObjectMapper(), address, address.resolve("list"));
        forge = new ForgeBuilds(new ObjectMapper(), address, address.resolve("list"));
    }

    @AfterEach
    void stop() {
        repository.stop(0);
    }

    private void answer(String path, String content) {
        answers.put(path, content.getBytes(StandardCharsets.UTF_8));
    }

    /** @return how large it is */
    private int answerInstaller(String path, String profile, String... others) throws IOException {
        ByteArrayOutputStream jar = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(jar)) {
            for (String other : others) {
                zip.putNextEntry(new ZipEntry(other));
            }
            zip.putNextEntry(new ZipEntry("install_profile.json"));
            zip.write(profile.getBytes(StandardCharsets.UTF_8));
        }
        answers.put(path, jar.toByteArray());
        answer(path + ".sha256", SHA256 + "\n");
        return jar.size();
    }

    @ParameterizedTest
    @CsvSource({"21.1.269, 1.21.1", "21.0.167, 1.21", "20.4.253, 1.20.4", "21.11.42, 1.21.11", "26.1.2.130, 26.1.2",
            "26.2.0.95, 26.2"})
    void knowsWhichMinecraftANeoForgeIsFor(String build, String minecraft) {
        assertThat(NeoForgeBuilds.minecraftOf(build)).isEqualTo(minecraft);
    }

    @Test
    void takesTheNewestFinishedNeoForge() throws IOException {
        answer("/list", """
                {"isSnapshot": false, "versions": ["0.25w14craftmine.3-beta", "26.3.0.9", "26.3.0.119", "26.3.0.20",
                  "26.4.1.7-beta", "26.1.0.0-alpha.1+snapshot-1"]}""");
        int size = answerInstaller("/net/neoforged/neoforge/26.3.0.119/neoforge-26.3.0.119-installer.jar", """
                {"serverJarPath": "{LIBRARY_DIR}/net/minecraft/server/{MINECRAFT_VERSION}/server.jar",
                 "processors": [{"sides": ["client"]}, {"sides": ["server"]}, {"args": []}]}""", "data/unix_args.txt");

        assertThat(neoForge.versions()).containsExactly("26.3");
        assertThat(neoForge.unfinished()).containsExactly("26.4.1");
        assertThat(neoForge.newest("26.3")).isEqualTo(new Build("26.3.0.119", "libraries/net/minecraft/server/26.3/server.jar",
                List.of(), List.of(), Optional.of(new Installer(
                        new Part(".chunkyard/installer.jar",
                                address + "net/neoforged/neoforge/26.3.0.119/neoforge-26.3.0.119-installer.jar", SHA256, size),
                        List.of("-jar", ".chunkyard/installer.jar", "--installServer"), "MainClass: ", 3,
                        List.of("@libraries/net/neoforged/neoforge/26.3.0.119/unix_args.txt"),
                        List.of(".chunkyard/installer.jar", "installer.jar.log", "run.sh", "run.bat", "user_jvm_args.txt",
                                "README.txt")))));
    }

    @Test
    void findsTheFirstNeoForgeUnderItsOldName() throws IOException {
        answerInstaller("/net/neoforged/forge/1.20.1-47.1.106/forge-1.20.1-47.1.106-installer.jar", "{}",
                "data/unix_args.txt");

        assertThat(neoForge.build("1.20.1", "47.1.106").installer().orElseThrow().program())
                .containsExactly("@libraries/net/neoforged/forge/1.20.1-47.1.106/unix_args.txt");
    }

    @Test
    void takesTheForgeThatItsMakersRecommend() throws IOException {
        answer("/list", """
                {"promos": {"1.16.5-latest": "36.2.42", "1.16.5-recommended": "36.2.34", "26.4.1-latest": "68.0.2"}}""");
        answerInstaller("/net/minecraftforge/forge/1.16.5-36.2.34/forge-1.16.5-36.2.34-installer.jar", """
                {"path": "net.minecraftforge:forge:1.16.5-36.2.34"}""");
        answerInstaller("/net/minecraftforge/forge/1.12.2-14.23.5.2768/forge-1.12.2-14.23.5.2768-installer.jar", """
                {"install": {"filePath": "forge-1.12.2-14.23.5.2768-universal.jar"}}""");

        assertThat(forge.versions()).containsExactly("1.16.5");
        assertThat(forge.unfinished()).containsExactly("26.4.1");
        Build build = forge.newest("1.16.5");
        assertThat(build.minecraft()).isEqualTo("minecraft_server.1.16.5.jar");
        assertThat(build.installer().orElseThrow().program()).containsExactly("-jar", "forge-1.16.5-36.2.34.jar");
        assertThat(forge.build("1.12.2", "14.23.5.2768").installer().orElseThrow().program())
                .containsExactly("-jar", "forge-1.12.2-14.23.5.2768-universal.jar");
    }
}
