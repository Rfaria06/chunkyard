package chunkyard.core.setting;

import static chunkyard.core.Playground.START;
import static chunkyard.core.Playground.assertRefused;
import static chunkyard.core.Playground.await;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.mod.ModCatalogs;
import chunkyard.core.mod.ModShelf;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.setting.SettingNow.Applies;
import chunkyard.core.setting.port.SettingChanges;
import chunkyard.core.world.WorldShelf;

class SettingsTest {

    private static final String NEW = "26.4.1";
    private static final String OLD = "1.12.2";

    private final Playground ground = new Playground();
    private final WorldShelf shelf = new WorldShelf(ground.folders, ground.properties);
    private final GameRules rules = new GameRules(ground.fleet, shelf);
    private final ModShelf mods = new ModShelf(ground.folders, new ModCatalogs(List.of()),
            (kind, jar) -> Optional.empty());
    private final ManageSettings settings = new ManageSettings(ground.fleet, ground.runtime, ground.properties,
            ground.control, rules, mods, new Changes(), ground.diary, () -> ground.runtime.now);
    /** The game rules of the only world, as Minecraft knows them. */
    private final Map<String, String> known = new ConcurrentHashMap<>(Map.of("fire_spread_radius_around_player", "128"));

    SettingsTest() {
        ground.runtime.answers = (server, line) -> {
            String[] words = line.split(" ");
            if (!words[0].equals("gamerule")) {
                return Optional.empty();
            }
            if (words.length > 2) {
                known.put(words[1], words[2]);
                return Optional.of("Game rule " + words[1] + " is now set to " + words[2]);
            }
            return Optional.of("Game rule " + words[1] + " is currently set to " + known.getOrDefault(words[1], "false"));
        };
        ground.fleet.listen(rules);
    }

    @AfterEach
    void close() {
        ground.close();
    }

    @Test
    void aNewServerFollowsMostChangesRightAway() {
        ServerId server = ground.onlineServer(NEW);

        change(server, Setting.DIFFICULTY, "hard");
        change(server, Setting.VIEW_DISTANCE, "16");
        change(server, Setting.SPAWN_PROTECTION, "false");
        change(server, Setting.FLYING, "true");
        change(server, Setting.MESSAGE, "123");

        assertThat(ground.control.changes).containsExactly("difficulty=hard as String", "view_distance=16 as Integer",
                "spawn_protection_radius=0 as Integer", "allow_flight=true as Boolean", "motd=123 as String");
        assertThat(settings.list(ground.alex, server)).noneMatch(SettingNow::waiting)
                .filteredOn(setting -> setting.applies() != Applies.RIGHT_AWAY)
                .extracting(SettingNow::setting).containsExactly(Setting.MEMORY);
    }

    @Test
    void theStatusSaysHowManyCanPlayAsSoonAsThatChanges() {
        ServerId server = ground.onlineServer(NEW);

        change(server, Setting.MAX_PLAYERS, "8");

        assertThat(ground.fleet.now(server).status().maxPlayers()).isEqualTo(8);
    }

    @Test
    void anOldServerFollowsWhatItsConsoleCanDo() {
        ServerId server = ground.onlineServer(OLD);

        change(server, Setting.DIFFICULTY, "hard");
        change(server, Setting.ALLOWLIST, "false");
        change(server, Setting.VIEW_DISTANCE, "6");

        assertThat(ground.typed(server)).contains("difficulty hard", "whitelist off");
        assertThat(get(server, Setting.DIFFICULTY)).extracting(SettingNow::value, SettingNow::waiting)
                .containsExactly("hard", false);
        assertThat(get(server, Setting.VIEW_DISTANCE)).extracting(SettingNow::applies, SettingNow::waiting)
                .containsExactly(Applies.AFTER_RESTART, true);

        ground.stop(server);
        assertThat(get(server, Setting.VIEW_DISTANCE)).extracting(SettingNow::applies, SettingNow::waiting)
                .containsExactly(Applies.WITH_NEXT_START, false);
        ground.start(server);
        assertThat(ground.folders.read(server, "server.properties").orElseThrow())
                .contains("difficulty=3", "view-distance=6");
        assertThat(get(server, Setting.DIFFICULTY).value()).isEqualTo("hard");
    }

    @Test
    void aVersionOnlyShowsWhatItHas() {
        assertThat(settings.list(ground.alex, ground.stoppedServer(OLD))).extracting(SettingNow::setting)
                .contains(Setting.DIFFICULTY, Setting.PVP)
                .doesNotContain(Setting.SLEEPING, Setting.PHANTOMS, Setting.SIMULATION_DISTANCE);
        assertThat(settings.list(ground.alex, ground.stoppedServer(NEW))).extracting(SettingNow::setting)
                .containsExactly(Setting.values());
    }

    @Test
    void gameRulesAreAskedAndToldOnTheConsoleWithoutAnybodySeeingIt() {
        ServerId server = ground.onlineServer(NEW);
        // Somebody changed it in the game.
        known.put("keep_inventory", "true");

        assertThat(get(server, Setting.KEEP_INVENTORY).value()).isEqualTo("true");
        change(server, Setting.FIRE, "false");
        change(server, Setting.SLEEPING, "50");

        assertThat(known).containsEntry("fire_spread_radius_around_player", "0")
                .containsEntry("players_sleeping_percentage", "50");
        assertThat(get(server, Setting.FIRE).value()).isEqualTo("false");
        known.put("fire_spread_radius_around_player", "64");
        assertThat(get(server, Setting.FIRE).value()).isEqualTo("true");
    }

    @Test
    void gameRulesOfAServerThatIsOffWaitForItsNextStart() {
        ServerId server = ground.onlineServer(NEW);
        known.put("keep_inventory", "true");
        assertThat(get(server, Setting.KEEP_INVENTORY).value()).isEqualTo("true");
        ground.stop(server);

        assertThat(get(server, Setting.KEEP_INVENTORY).value()).isEqualTo("true");
        change(server, Setting.PVP, "false");
        change(server, Setting.KEEP_INVENTORY, "false");
        assertThat(get(server, Setting.KEEP_INVENTORY).value()).isEqualTo("false");
        assertThat(known).containsEntry("keep_inventory", "true");

        ground.start(server);
        await(() -> known.get("keep_inventory").equals("false"));
        await(() -> shelf.note(server, "world", WorldShelf.WAITING_RULE + Setting.KEEP_INVENTORY).isEmpty());
        // Changed in the game since, which must survive the next start.
        known.put("keep_inventory", "true");
        ground.stop(server);
        ground.start(server);
        assertThat(get(server, Setting.KEEP_INVENTORY).value()).isEqualTo("true");
    }

    @Test
    void everyChangeIsRememberedAndCanBeTakenBack() {
        ServerId server = ground.stoppedServer(NEW);

        change(server, Setting.DIFFICULTY, "hard");
        change(server, Setting.DIFFICULTY, "hard");
        change(server, Setting.DIFFICULTY, "easy");

        assertThat(settings.changes(ground.alex, server)).containsExactly(
                new SettingChange(Setting.DIFFICULTY, "hard", "easy", "alex", START),
                new SettingChange(Setting.DIFFICULTY, "easy", "hard", "alex", START));
    }

    @Test
    void theNameChangesRightAwayAndTheMessageWithIt() {
        ServerId server = ground.stoppedServer(NEW);

        change(server, Setting.NAME, " Winter break ");
        assertThat(ground.fleet.now(server).server().name()).isEqualTo("Winter break");
        assertThat(get(server, Setting.MESSAGE).value()).isEqualTo("Winter break");

        change(server, Setting.MESSAGE, "Come in");
        change(server, Setting.NAME, "Two");
        assertThat(get(server, Setting.MESSAGE).value()).isEqualTo("Come in");
    }

    @Test
    void anotherAmountOfMemoryCountsAfterARestart() {
        ServerId server = ground.onlineServer(NEW);

        assertRefused(ErrorCode.SETTING_INVALID, () -> change(server, Setting.MEMORY, "64000"));
        change(server, Setting.MEMORY, "6144");

        assertThat(get(server, Setting.MEMORY)).extracting(SettingNow::value, SettingNow::waiting, SettingNow::min,
                SettingNow::max).containsExactly("6144", true, 2048, 14336);
        ground.stop(server);
        ground.start(server);
        assertThat(get(server, Setting.MEMORY).waiting()).isFalse();
    }

    @Test
    void aServerWithManyModsShouldHaveMoreMemory() {
        ServerId server = ground.newServer(ServerKind.FABRIC, NEW);
        assertThat(get(server, Setting.MEMORY).normal()).isEqualTo("4096");

        IntStream.range(0, 120).forEach(number -> ground.folders.write(server, "mods/mod-" + number + ".jar", "a mod"));

        assertThat(get(server, Setting.MEMORY).normal()).isEqualTo("6144");
    }

    @Test
    void aGameRuleCountsInEveryDimensionOfAServerWithPlugins() {
        ServerId server = ground.newServer(ServerKind.PAPER, "26.4.1");
        ground.getOnline(server);

        change(server, Setting.KEEP_INVENTORY, "true");

        assertThat(ground.typed(server)).contains("minecraft:gamerule keep_inventory true",
                "minecraft:execute in minecraft:the_nether run gamerule keep_inventory true",
                "minecraft:execute in minecraft:the_end run gamerule keep_inventory true");
        assertThat(get(server, Setting.KEEP_INVENTORY).value()).isEqualTo("true");
    }

    @Test
    void whatCannotWorkIsRefused() {
        ServerId server = ground.stoppedServer(OLD);

        assertRefused(ErrorCode.SETTING_INVALID, () -> change(server, Setting.DIFFICULTY, "hard\nop robin"));
        assertRefused(ErrorCode.SETTING_INVALID, () -> change(server, Setting.MAX_PLAYERS, "0"));
        assertRefused(ErrorCode.SETTING_INVALID, () -> change(server, Setting.NAME, "  "));
        assertRefused(ErrorCode.SETTING_NOT_FOUND, () -> change(server, Setting.SLEEPING, "50"));
        assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> settings.list(ground.robin, server));
        assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> settings.changes(ground.robin, server));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> settings.change(ground.robin, server, Setting.PVP, "false"));
    }

    private void change(ServerId server, Setting setting, String value) {
        settings.change(ground.alex, server, setting, value);
    }

    private SettingNow get(ServerId server, Setting setting) {
        return settings.list(ground.alex, server).stream()
                .filter(now -> now.setting() == setting).findFirst().orElseThrow();
    }

    private static final class Changes implements SettingChanges {

        private final List<SettingChange> newestFirst = new ArrayList<>();

        @Override
        public void add(ServerId server, SettingChange change) {
            newestFirst.addFirst(change);
        }

        @Override
        public List<SettingChange> of(ServerId server, int most) {
            return List.copyOf(newestFirst);
        }
    }
}
