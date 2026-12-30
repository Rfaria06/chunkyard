package chunkyard.adapter.fabric;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.jar.Attributes.Name;
import java.util.jar.JarInputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import chunkyard.core.server.port.ServerSoftware.Build;
import chunkyard.core.server.port.ServerSoftware.Part;
import tools.jackson.databind.ObjectMapper;

/** Answers are cut down from what Fabric really sends. */
class FabricBuildsTest {

    private static final String SHA256 = "d0c5a082e07410aaff9de7ab196aa6b4236002870f9ba3ad5c1260fcce5110ad";

    private HttpServer fabric;
    private URI address;
    private FabricBuilds builds;

    @BeforeEach
    void start() throws IOException {
        fabric = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        address = URI.create("http://localhost:" + fabric.getAddress().getPort() + "/");
        Map<String, String> answers = Map.of(
                "/game", """
                        [{"version": "26.4.1", "stable": true}, {"version": "26.4-rc-2", "stable": false}]""",
                "/loader", """
                        [{"version": "0.21.0", "stable": false}, {"version": "0.20.1", "stable": true},
                         {"version": "0.19.5", "stable": true}]""",
                "/loader/26.4.1/0.20.1/server/json", """
                        {"mainClass": "net.fabricmc.loader.KnotServer", "arguments": {"game": [], "jvm": ["-XX:-UseX"]},
                         "libraries": [
                           {"name": "org.ow2.asm:asm:9.10.1", "url": "%1$s", "sha256": "ed82", "size": 126151},
                           {"name": "net.fabricmc:fabric-loader:0.20.1", "url": "%1$s"}]}""".formatted(address),
                "/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar.sha256", SHA256 + "\n");
        fabric.createContext("/", request -> {
            byte[] answer = answers.getOrDefault(request.getRequestURI().getPath(), "").getBytes(StandardCharsets.UTF_8);
            request.sendResponseHeaders(answer.length == 0 ? 404 : 200, answer.length == 0 ? -1 : answer.length);
            request.getResponseBody().write(answer);
            request.close();
        });
        fabric.start();
        builds = new FabricBuilds(new ObjectMapper(), address);
    }

    @AfterEach
    void stop() {
        fabric.stop(0);
    }

    @Test
    void knowsTheVersionsItWorksWith() {
        assertThat(builds.versions()).containsExactly("26.4.1");
        assertThat(builds.unfinished()).containsExactly("26.4-rc-2");
    }

    @Test
    void putsEverythingTogetherThatAServerNeeds() throws IOException {
        Build build = builds.newest("26.4.1");

        assertThat(build.name()).isEqualTo("0.20.1");
        assertThat(build.minecraft()).isEqualTo("server.jar");
        assertThat(build.arguments()).containsExactly("-XX:-UseX");
        assertThat(build.parts()).startsWith(
                new Part("libraries/org/ow2/asm/asm/9.10.1/asm-9.10.1.jar",
                        address + "org/ow2/asm/asm/9.10.1/asm-9.10.1.jar", "ed82", 126151),
                new Part("libraries/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar",
                        address + "net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar", SHA256, 0));
        Part launcher = build.parts().getLast();
        assertThat(launcher.path()).isEqualTo("fabric-server-launch.jar");
        byte[] content;
        try (var download = builds.download(launcher)) {
            content = download.readAllBytes();
        }
        assertThat(Launcher.checksum(content)).isEqualTo(launcher.checksum());
        try (JarInputStream jar = new JarInputStream(new ByteArrayInputStream(content))) {
            assertThat(jar.getManifest().getMainAttributes().getValue(Name.CLASS_PATH)).isEqualTo(
                    "libraries/org/ow2/asm/asm/9.10.1/asm-9.10.1.jar "
                            + "libraries/net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar");
            assertThat(jar.getNextEntry().getName()).isEqualTo("fabric-server-launch.properties");
            assertThat(jar).hasContent("launch.mainClass=net.fabricmc.loader.KnotServer");
        }
    }
}
