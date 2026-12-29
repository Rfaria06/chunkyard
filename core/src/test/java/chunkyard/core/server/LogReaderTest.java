package chunkyard.core.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import chunkyard.core.server.LogLine.Kind;

class LogReaderTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            NORMAL      | [12:00:00] [Server thread/INFO]: Preparing level "world"
            CHAT        | [12:00:00] [Server thread/INFO]: <mika> who took my iron
            CHAT        | [12:00:00] [Server thread/INFO]: [Not Secure] <mika> who took my iron
            CHAT        | [12:00:00] [Server thread/INFO]: [Server] The server stops in 10 seconds.
            CHAT        | [12:00:00] [Server thread/INFO]: * mika waves
            JOINED      | [12:00:00] [Server thread/INFO]: sofie joined the game
            JOINED      | [12:00:00] [Server thread/INFO]: System chat: sofie joined the game
            ADVANCEMENT | [12:00:00] [Server thread/INFO]: mika has made the advancement [Cover Me with Diamonds]
            WARNING     | [12:00:00] [Server thread/WARN]: Can't keep up! Is the server overloaded?
            ERROR       | [12:00:00] [main/ERROR]: Failed to start the minecraft server
            NORMAL      | Starting net.minecraft.server.Main
            """)
    void sortsLines(Kind kind, String printed) {
        assertThat(LogReader.read(Instant.EPOCH, printed).kind()).isEqualTo(kind);
    }

    @Test
    void leavesOutWhatStandsInFront() {
        assertThat(LogReader.read(Instant.EPOCH, "[12:00:00] [Server thread/INFO]: Saving [the] world: now").text())
                .isEqualTo("Saving [the] world: now");
        assertThat(LogReader.read(Instant.EPOCH, "[12:00:00] [Server thread/INFO]: [Not Secure] <mika> hi").text())
                .isEqualTo("<mika> hi");
    }

    @Test
    void knowsWhatOnlyChunkyardCaresAbout() {
        assertThat(LogReader.isAboutChunkyard(LogReader.read(Instant.EPOCH,
                "[12:00:00] [Server thread/INFO]: RPC Connection #2: Update view distance from 6 to 12"))).isTrue();
        assertThat(LogReader.isAboutChunkyard(LogReader.read(Instant.EPOCH,
                "[12:00:00] [Server thread/INFO]: <mika> RPC Connection #2: hi"))).isFalse();
    }

    @Test
    void understandsTheAnswerToList() {
        assertThat(LogReader.whoIsListed(LogReader.read(Instant.EPOCH,
                "[12:00:00] [Server thread/INFO]: System chat: There are 2 of a max of 20 players online: mika, sofie")))
                .containsExactly("mika", "sofie");
        LogLine nobody = LogReader.read(Instant.EPOCH,
                "[12:00:00] [Server thread/INFO]: There are 0 of a max of 20 players online: ");
        assertThat(LogReader.whoIsListed(nobody)).isEmpty();
        assertThat(LogReader.isOnline(nobody)).isTrue();
    }
}
