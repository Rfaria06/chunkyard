package chunkyard.adapter.minecraft;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.player.PlayerId;
import chunkyard.core.player.Profile;
import chunkyard.core.player.port.PlayerFiles.Banned;
import chunkyard.core.player.port.PlayerFiles.Operator;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerFolders;
import tools.jackson.databind.ObjectMapper;

class JsonPlayerFilesTest {

    private static final Profile JEB = new Profile(
            new PlayerId(UUID.fromString("853c80ef-3c37-49fd-aa49-938b674adae6")), "jeb_");

    private final Map<String, String> folder = new HashMap<>();
    private final ServerId server = new ServerId(UUID.randomUUID());
    /** Only reads and writes, which is all that is needed here. */
    private final ServerFolders folders = (ServerFolders) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {ServerFolders.class}, (_, method, arguments) -> switch (method.getName()) {
                case "read" -> Optional.ofNullable(folder.get(arguments[1]));
                case "write" -> folder.put((String) arguments[1], (String) arguments[2]);
                default -> throw new UnsupportedOperationException(method.getName());
            });
    private final JsonPlayerFiles files = new JsonPlayerFiles(folders, new ObjectMapper());

    /** Written by Minecraft 26.4.1. */
    @Test
    void readsWhatMinecraftWrites() {
        folder.put("ops.json", """
                [
                  {
                    "uuid": "853c80ef-3c37-49fd-aa49-938b674adae6",
                    "name": "jeb_",
                    "level": 3,
                    "bypassesPlayerLimit": false
                  }
                ]""");
        folder.put("banned-players.json", """
                [
                  {
                    "uuid": "853c80ef-3c37-49fd-aa49-938b674adae6",
                    "name": "jeb_",
                    "created": "2026-12-29 15:43:55 +0000",
                    "source": "Server",
                    "expires": "forever",
                    "reason": "was mean: \\"yes\\""
                  }
                ]""");
        folder.put("usercache.json",
                "[{\"uuid\":\"853c80ef-3c37-49fd-aa49-938b674adae6\",\"name\":\"jeb_\",\"expiresOn\":\"2027-01-29 15:43:54 +0000\"}]");

        assertThat(files.operators(server)).containsExactly(new Operator(JEB, 3));
        assertThat(files.banned(server))
                .containsExactly(new Banned(JEB, "was mean: \"yes\"", Instant.parse("2026-12-29T15:43:55Z")));
        assertThat(files.recent(server)).containsExactly(JEB);
        assertThat(files.allowed(server)).isEmpty();
    }

    @Test
    void writesWhatItCanRead() {
        Banned ban = new Banned(JEB, "", Instant.parse("2026-12-29T15:43:55Z"));
        files.setAllowed(server, List.of(JEB));
        files.setOperators(server, List.of(new Operator(JEB, 4)));
        files.setBanned(server, List.of(ban));

        assertThat(files.allowed(server)).containsExactly(JEB);
        assertThat(files.operators(server)).containsExactly(new Operator(JEB, 4));
        assertThat(files.banned(server)).containsExactly(ban);
        assertThat(folder.get("banned-players.json")).contains("\"expires\" : \"forever\"", "Banned by an operator.");
    }

    @Test
    void oneBrokenEntryDoesNotHideTheOthers() {
        folder.put("whitelist.json", "[{\"name\": \"nobody\"}, {\"uuid\": \"x\", \"name\": \"y\"}, "
                + "{\"uuid\": \"853c80ef-3c37-49fd-aa49-938b674adae6\", \"name\": \"jeb_\"}]");
        assertThat(files.allowed(server)).containsExactly(JEB);
    }

    /** Taking it for an empty list would throw out everybody as soon as somebody is added. */
    @ParameterizedTest
    @ValueSource(strings = {"", "[{\"uuid\"", "{}"})
    void aBrokenFileIsNoEmptyList(String content) {
        folder.put("whitelist.json", content);
        folder.put("usercache.json", content);

        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(() -> files.allowed(server))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.PLAYERS_UNREADABLE);
        assertThat(files.recent(server)).isEmpty();
    }
}
