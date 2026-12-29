package chunkyard.adapter.mojang;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.player.PlayerId;
import chunkyard.core.player.Profile;
import tools.jackson.databind.ObjectMapper;

/** Answers are cut down from what Mojang really sends. */
class MojangProfilesTest {

    private static final String ID = "853c80ef3c3749fdaa49938b674adae6";

    private final List<String> asked = new CopyOnWriteArrayList<>();
    private HttpServer mojang;
    private MojangProfiles profiles;

    @BeforeEach
    void start() throws IOException {
        // Mojang names another computer, but only the path counts.
        String textures = Base64.getEncoder().encodeToString("""
                {"textures": {"SKIN": {"url": "http://somewhere.example/texture/7fd9"}}}
                """.getBytes(StandardCharsets.UTF_8));
        Map<String, String> answers = Map.of(
                "/names/jeb_", "{\"id\": \"" + ID + "\", \"name\": \"jeb_\"}",
                "/names/JEB_", "{\"id\": \"" + ID + "\", \"name\": \"jeb_\"}",
                "/names/plain", "{\"id\": \"" + ID.replace('8', '9') + "\", \"name\": \"plain\"}",
                "/profiles/" + ID, "{\"properties\": [{\"name\": \"textures\", \"value\": \"" + textures + "\"}]}",
                "/profiles/" + ID.replace('8', '9'), "{\"properties\": []}",
                "/texture/7fd9", "a picture");
        mojang = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        mojang.createContext("/", request -> {
            String path = request.getRequestURI().getPath();
            asked.add(path);
            byte[] answer = answers.getOrDefault(path, "").getBytes(StandardCharsets.UTF_8);
            request.sendResponseHeaders(answer.length == 0 ? 404 : 200, answer.length == 0 ? -1 : answer.length);
            request.getResponseBody().write(answer);
            request.close();
        });
        mojang.start();
        URI address = URI.create("http://localhost:" + mojang.getAddress().getPort());
        profiles = new MojangProfiles(new ObjectMapper(), address.resolve("/names/"), address.resolve("/profiles/"),
                address.resolve("/"));
    }

    @AfterEach
    void stop() {
        mojang.stop(0);
    }

    @Test
    void findsPeopleByName() {
        assertThat(profiles.find("JEB_"))
                .contains(new Profile(new PlayerId(UUID.fromString("853c80ef-3c37-49fd-aa49-938b674adae6")), "jeb_"));
        assertThat(profiles.find("nobody")).isEmpty();
    }

    @Test
    void knowsWhatTheyWear() {
        assertThat(profiles.skin("jeb_").orElseThrow()).asString(StandardCharsets.UTF_8).isEqualTo("a picture");
        assertThat(profiles.skin("plain")).isEmpty();
        assertThat(profiles.skin("nobody")).isEmpty();
    }

    @Test
    void remembersWhatMojangSaid() {
        profiles.skin("jeb_");
        profiles.skin("jeb_");
        profiles.find("JEB_");
        assertThat(asked).hasSize(3);

        mojang.stop(0);
        assertThat(profiles.find("jeb_")).isPresent();
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(() -> profiles.find("somebody"))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.MINECRAFT_UNREACHABLE);
    }
}
