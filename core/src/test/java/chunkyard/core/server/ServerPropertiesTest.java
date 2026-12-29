package chunkyard.core.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ServerPropertiesTest {

    private final InMemoryFolders folders = new InMemoryFolders();
    private final ServerProperties properties = new ServerProperties(folders);
    private final ServerId server = new ServerId(UUID.randomUUID());

    @Test
    void aChangeWaitsUntilTheServerStarts() {
        folders.write(server, "server.properties", "view-distance=10\nmotd=Höhle\n");

        properties.change(server, Map.of("view-distance", "16"));
        // The running server writes its file anew.
        folders.write(server, "server.properties", "view-distance=10\nmotd=Höhle\nwhite-list=true\n");

        assertThat(properties.get(server, "view-distance")).contains("16");
        assertThat(properties.isWaiting(server, "view-distance")).isTrue();
        properties.prepareStart(server, Map.of("query.port", "1"));
        assertThat(folders.read(server, "server.properties").orElseThrow())
                .contains("view-distance=16", "motd=H\\u00F6hle", "white-list=true", "query.port=1");
        assertThat(properties.isWaiting(server, "view-distance")).isFalse();
        assertThat(properties.get(server, "motd")).contains("Höhle");
    }

    @Test
    void takingAChangeBackLeavesNothingToWaitFor() {
        folders.write(server, "server.properties", "view-distance=10\n");

        properties.change(server, Map.of("view-distance", "16"));
        properties.change(server, Map.of("view-distance", "10"));

        assertThat(properties.isWaiting(server, "view-distance")).isFalse();
    }

    @Test
    void whatTheServerFollowsAlreadyIsStillWrittenDown() {
        folders.write(server, "server.properties", "difficulty=easy\n");

        properties.isFollowed(server, "difficulty", "hard");

        assertThat(properties.isWaiting(server, "difficulty")).isFalse();
        assertThat(properties.get(server, "difficulty")).contains("hard");
        properties.change(server, Map.of("difficulty", "easy"));
        assertThat(properties.isWaiting(server, "difficulty")).isTrue();
        properties.prepareStart(server, Map.of());
        assertThat(folders.read(server, "server.properties").orElseThrow()).contains("difficulty=easy");
    }
}
