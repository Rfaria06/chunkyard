package chunkyard.core.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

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
            JOINED      | [12:00:00] [Server thread/INFO] [minecraft/MinecraftServer]: sofie joined the game
            CHAT        | [12:00:00] [Server thread/INFO] [minecraft/MinecraftServer]: [Not Secure] <mika> who took my iron
            ERROR       | \u001B[m\u001B[1;31m[12:00:00.749] [main/ERROR] [loading.ModSorter/LOADING]: Missing dependencies
            NORMAL      | [12:00:00 INFO]: Preparing level "world"
            NORMAL      | [12:00:00 INFO]: [LuckPerms] Enabling LuckPerms v5.5.95
            CHAT        | [12:00:00 INFO]: [Not Secure] [mika] who took my iron
            CHAT        | [12:00:00 INFO]: [Server] The server stops in 10 seconds.
            CHAT        | [12:00:00 INFO]: <mika> who took my iron
            JOINED      | [12:00:00 INFO]: System chat: sofie joined the game
            WARNING     | [12:00:00 WARN]: Can't keep up! Is the server overloaded?
            ERROR       | [12:00:00 ERROR]: Could not load plugin 'Homes.jar' in folder 'plugins'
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

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Maps.jar    | [12:00:00 ERROR]: [ModernPluginLoadingStrategy] Could not load 'plugins/Maps.jar' in 'plugins'
            Maps.jar    | [12:00:00 ERROR]: Could not load 'plugins/Maps.jar' in folder 'plugins'
            Maps.jar    | [12:00:00 ERROR]: [DirectoryProviderSource] Error loading plugin: Directory 'plugins/Maps.jar' does not
            Maps v1.2   | [12:00:00 ERROR]: Error occurred while enabling Maps v1.2 (Is it up to date?)
                        | [12:00:00 INFO]: <mika> Could not load 'plugins/Maps.jar' in 'plugins'
            """)
    void noticesPluginsThatPaperGoesOnWithout(String plugin, String printed) {
        assertThat(LogReader.whatDidNotLoad(LogReader.read(Instant.EPOCH, printed)))
                .isEqualTo(Optional.ofNullable(plugin));
    }

    @Test
    void leavesOutColors() {
        assertThat(LogReader.read(Instant.EPOCH, "[12:00:00] [Server thread/INFO]: There are §f0§f/§f20§f players online:")
                .text()).isEqualTo("There are 0/20 players online:");
    }

    @Test
    void noticesPeopleWhateverAPluginSaysAboutThem() {
        assertThat(LogReader.whoJoined(LogReader.read(Instant.EPOCH, "[12:00:00 INFO]: mika[/192.168.1.20:52222] logged in "
                + "with entity id 12 at ([world]0.5, 64.0, 0.5)"))).contains("mika");
        assertThat(LogReader.whoLeft(LogReader.read(Instant.EPOCH, "[12:00:00 INFO]: mika lost connection: Disconnected")))
                .contains("mika");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[12:00:00] [Server thread/INFO]: Server empty for 60 seconds, pausing",
            "[12:00:00] [Server thread/INFO] [minecraft/MinecraftServer]: Server empty for 10 seconds, pausing",
            "[12:00:00 INFO]: Server empty for 60 seconds, pausing"})
    void noticesThatAServerPauses(String printed) {
        assertThat(LogReader.isPaused(LogReader.read(Instant.EPOCH, printed))).isTrue();
    }

    @Test
    void doesNotBelieveWhatPeopleSayAboutTheServer() {
        assertThat(LogReader.isPaused(LogReader.read(Instant.EPOCH,
                "[12:00:00] [Server thread/INFO]: <mika> Server empty for 60 seconds, pausing"))).isFalse();
        assertThat(LogReader.isBehind(LogReader.read(Instant.EPOCH,
                "[12:00:00] [Server thread/INFO]: <mika> Can't keep up! Help"))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[12:00:00] [Server thread/WARN]: Can't keep up! Is the server overloaded? Running 2105ms or 42 ticks behind",
            "[12:00:00] [Server thread/WARN]: Can't keep up! Did the system time change, or is the server overloaded? "
                    + "Running 2356ms behind, skipping 47 tick(s)",
            "[12:00:00 WARN]: Can't keep up! Is the server overloaded? Running 2005ms or 40 ticks behind"})
    void noticesThatAServerCannotKeepUp(String printed) {
        assertThat(LogReader.isBehind(LogReader.read(Instant.EPOCH, printed))).isTrue();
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
