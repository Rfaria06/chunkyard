package chunkyard.core.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class JavaChoiceTest {

    @ParameterizedTest
    @CsvSource({"8, 8", "16, 17", "17, 17", "21, 21", "25, 25", "29, 29"})
    void takesTheNextJavaThatStillGetsFixes(int needed, int chosen) {
        assertThat(JavaChoice.atLeast(needed)).isEqualTo(chosen);
    }

    @ParameterizedTest
    @CsvSource({"2048, 1536", "4096, 3072", "12288, 10752"})
    void leavesRoomForJavaItself(int memory, int heap) {
        assertThat(JavaChoice.arguments(server("26.4.1", 25, memory), List.of(), List.of("-jar", "server.jar"))).contains("-Xmx" + heap + "M");
    }

    @Test
    void chatCannotRunCodeOnOldServers() {
        assertThat(JavaChoice.arguments(server("1.12.2", 8, 2048), List.of(), List.of("-jar", "server.jar")))
                .contains("-Dlog4j.configurationFile=log4j2-before-1.17.xml");
        assertThat(JavaChoice.arguments(server("1.17.1", 17, 2048), List.of(), List.of("-jar", "server.jar"))).contains("-Dlog4j2.formatMsgNoLookups=true");
        assertThat(JavaChoice.arguments(server("1.18", 17, 2048), List.of(), List.of("-jar", "server.jar"))).contains("-Dlog4j2.formatMsgNoLookups=true");
        assertThat(JavaChoice.arguments(server("1.18.1", 17, 2048), List.of(), List.of("-jar", "server.jar"))).noneMatch(argument -> argument.contains("log4j"));
    }

    private static Server server(String version, int java, int memory) {
        return new Server(new ServerId(UUID.randomUUID()), "One", Picture.MEADOW, ServerKind.VANILLA, version, java, memory, 25565,
                JoinKey.random(), "alex", true, false, Optional.empty(), Duration.ZERO);
    }
}
