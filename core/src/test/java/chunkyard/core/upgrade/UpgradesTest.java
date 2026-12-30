package chunkyard.core.upgrade;

import static chunkyard.core.Playground.assertRefused;
import static chunkyard.core.Playground.await;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.backup.Attention;
import chunkyard.core.backup.Attention.Kind;
import chunkyard.core.backup.Backup;
import chunkyard.core.backup.BackupTestVault;
import chunkyard.core.backup.BackupVault;
import chunkyard.core.backup.InMemoryStorage;
import chunkyard.core.backup.SafetyNet;
import chunkyard.core.job.JobKind;
import chunkyard.core.mod.FakeCatalog;
import chunkyard.core.mod.Friends;
import chunkyard.core.mod.ManageMods;
import chunkyard.core.mod.ModCatalogs;
import chunkyard.core.mod.ModChanges;
import chunkyard.core.mod.ModFit;
import chunkyard.core.mod.ModFit.Fit;
import chunkyard.core.mod.ModMover;
import chunkyard.core.mod.ModNow;
import chunkyard.core.mod.ModShelf;
import chunkyard.core.mod.ModUpdates;
import chunkyard.core.mod.ModpackCatalogs;
import chunkyard.core.mod.ModpackInstaller;
import chunkyard.core.mod.ModpackNews;
import chunkyard.core.mod.Release;
import chunkyard.core.mod.Setback;
import chunkyard.core.mod.UpgradeSetback;
import chunkyard.core.mod.port.JarReader;
import chunkyard.core.server.FakeSoftware;
import chunkyard.core.server.FriendVersions;
import chunkyard.core.server.LogLine;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.ServerStatus.Step;
import chunkyard.core.server.ServerWatcher;
import chunkyard.core.server.StartChanges;
import chunkyard.core.server.ViewServers;
import chunkyard.core.server.port.ServerRuntime.RunEnd;
import chunkyard.core.setting.GameRules;
import chunkyard.core.setting.ManageSettings;
import chunkyard.core.setting.Setting;
import chunkyard.core.setting.SettingChange;
import chunkyard.core.setting.SettingMove;
import chunkyard.core.setting.port.SettingChanges;
import chunkyard.core.world.WorldShelf;

class UpgradesTest {

    private static final String OLD = "1.21.8";
    private static final String NEW = "26.4.1";

    private static final ModpackCatalogs NO_MODPACKS = new ModpackCatalogs(List.of());

    private final FakeCatalog catalog = new FakeCatalog();
    private final ModCatalogs sources = new ModCatalogs(List.of(catalog));
    private ModShelf shelf;
    private WorldShelf worlds;
    private BackupVault backups;
    private ModChanges changes;
    private final Playground ground = new Playground(this::changes);
    private final BackupTestVault vault = new BackupTestVault(ground, backups, worlds, ZoneOffset.UTC);
    private final ModMover mover = new ModMover(shelf, sources);
    private final FriendVersions friends = new FriendVersions(ground.releases);
    private final UpgradeScout scout = new UpgradeScout(ground.programs, mover, vault.net, ground.folders,
            () -> ground.runtime.now);
    private final UpgradeWatch watch = new UpgradeWatch(ground.fleet, vault.jobs, scout, shelf, friends);
    private final ManageUpgrades upgrades = new ManageUpgrades(ground.fleet, ground.programs, scout, mover, shelf, changes,
            vault.net, vault.runner, friends, ground.diary, () -> ground.runtime.now);
    private final ManageMods mods = new ManageMods(ground.fleet, shelf, sources, ground.programs, ground.runtime,
            ground.diary);
    private final ModUpdates updates = new ModUpdates(ground.fleet, vault.jobs, shelf, sources, ground.programs,
            new ModpackNews(shelf, NO_MODPACKS, ground.folders), () -> ground.runtime.now);

    UpgradesTest() {
        watch.teach(vault.runner);
        updates.teach(vault.runner);
        ground.releases.versions = List.of("26.5-snapshot-1", NEW, "26.4", OLD, "1.21.7");
        FakeSoftware.versions = Set.of(NEW, "26.4", OLD, "1.21.7");
    }

    private StartChanges changes(Playground ground) {
        shelf = new ModShelf(ground.folders, sources, new Labels());
        worlds = new WorldShelf(ground.folders, ground.properties);
        backups = new BackupVault(new InMemoryStorage(), ground.folders);
        changes = new ModChanges(shelf, sources, ground.programs, ground.folders,
                new SafetyNet(backups, worlds, ground.programs, () -> ground.runtime.now), worlds,
                new SettingMove(ground.properties, worlds), new ModpackInstaller(NO_MODPACKS, sources, shelf,
                        ground.programs, ground.folders, worlds), ground.diary, () -> ground.runtime.now);
        return changes;
    }

    private static final class Labels implements JarReader {
        @Override
        public Optional<Label> read(ServerKind kind, InputStream jar) throws IOException {
            return Optional.of(new Label("", new String(jar.readAllBytes(), StandardCharsets.UTF_8), "?", Friends.NEED_IT));
        }
    }

    @AfterEach
    void close() {
        ground.close();
    }

    private ServerId playedServer(ServerKind kind, String... projects) {
        ServerId server = ground.newServer(kind, OLD);
        ground.getOnline(server);
        ground.folders.write(server, "world/level.dat", "the castle");
        for (String project : projects) {
            mods.add(ground.alex, server, project);
        }
        if (projects.length > 0) {
            ground.restart(server);
        }
        return server;
    }

    private Server server(ServerId id) {
        return ground.fleet.now(id).server();
    }

    private void upgrade(ServerId server, boolean anyway) {
        var before = ground.runtime.runs.get(server);
        upgrades.upgrade(ground.alex, server, NEW, anyway);
        await(() -> ground.runtime.runs.get(server) != before && ground.state(server) == ServerState.STARTING);
    }

    private void crash(ServerId server, String... lines) {
        var run = ground.runtime.runs.get(server);
        run.prints(lines);
        run.end(RunEnd.FAILED);
        await(() -> ground.runtime.runs.get(server) != run);
    }

    private void look(JobKind kind, Optional<ServerId> server) {
        vault.runner.start(kind, server, Optional.empty(), Optional.empty());
        await(() -> vault.runner.running().isEmpty());
    }

    private Upgrades list(ServerId server) {
        return upgrades.list(ground.alex, server);
    }

    private String file(ServerId server, String path) {
        return ground.folders.read(server, path).orElse("nothing");
    }

    private ModNow mod(ServerId server, String project) {
        return mods.list(ground.alex, server).mods().stream()
                .filter(now -> now.mod().release().filter(release -> release.project().equals(project)).isPresent())
                .findFirst().orElseThrow();
    }

    @Test
    void whoeverDaresGetsWhatIsNotFinishedYet() {
        ServerId server = playedServer(ServerKind.PAPER);
        ground.releases.unfinished = List.of("27.0-snapshot-2", "27.0-snapshot-1");
        FakeSoftware.versions = Set.of(OLD);
        FakeSoftware.unfinished = Set.of(NEW, "27.0-snapshot-1");
        assertThat(upgrades.list(ground.alex, server).newer()).doesNotContain("27.0-snapshot-1");
        assertThat(upgrades.check(ground.alex, server, NEW).software()).isFalse();

        Upgrades daring = upgrades.dare(ground.alex, server, true);

        assertThat(daring.daring()).isTrue();
        assertThat(daring.newer()).startsWith("27.0-snapshot-1", NEW).doesNotContain("27.0-snapshot-2");
        assertThat(daring.next()).get().satisfies(next -> {
            assertThat(next.version()).isEqualTo("27.0-snapshot-1");
            assertThat(next.isReady()).isTrue();
        });
        assertThat(upgrades.check(ground.alex, server, NEW).finished()).isFalse();
        assertThat(ground.fleet.now(server).server().daring()).isTrue();

        assertThat(upgrades.dare(ground.alex, server, false).newer()).doesNotContain("27.0-snapshot-1");
        assertThat(upgrades.check(ground.alex, server, NEW).software()).isFalse();
        assertRefused(ErrorCode.ADMIN_ONLY, () -> upgrades.dare(ground.robin, server, true));
    }

    @Test
    void aServerMovesOnTogetherWithItsModsAndItsJava() {
        catalog.offers("backpacks", 1);
        catalog.offers("maps", 1);
        ServerId server = playedServer(ServerKind.FABRIC, "backpacks", "maps");
        ground.folders.write(server, "versions/" + OLD + "/unpacked.jar", "unpacked");
        catalog.offersFor(NEW, catalog.offers("backpacks", 2, "library"));
        catalog.offers("library", 1);
        assertThat(server(server).java()).isEqualTo(8);

        UpgradeCheck check = upgrades.check(ground.alex, server, NEW);
        assertThat(check.isReady()).isTrue();
        assertThat(check.java()).isEqualTo(25);
        assertThat(check.mods()).extracting(fit -> fit.mod().name(), ModFit::fit)
                .containsExactly(tuple("The backpacks", Fit.READY), tuple("The maps", Fit.READY));
        ground.print(server, "mika joined the game");
        await(() -> !ground.fleet.now(server).status().players().isEmpty());
        ground.runtime.now = Playground.START.plus(Duration.ofHours(1));
        var firstRun = ground.runtime.runs.get(server);
        upgrade(server, false);

        assertThat(firstRun.typed).contains("say The server moves to Minecraft 26.4.1 in 10 seconds. Its join page says what "
                + "you need then.", "stop");
        assertThat(server(server).version()).isEqualTo(NEW);
        assertThat(server(server).java()).isEqualTo(25);
        assertThat(file(server, "original.jar")).isEqualTo("the program of 26.4.1");
        assertThat(ground.folders.contains(server, "versions")).isFalse();
        assertThat(file(server, "mods/backpacks-2.jar")).isEqualTo("backpacks 2");
        assertThat(file(server, "mods/backpacks-1.jar")).isEqualTo("nothing");
        assertThat(file(server, "mods/library-1.jar")).isEqualTo("library 1");
        assertThat(file(server, "mods/maps-1.jar")).isEqualTo("maps 1");
        ground.getOnline(server);
        assertThat(vault.backups(server).getFirst()).satisfies(backup -> {
            assertThat(backup.reason()).isEqualTo(Backup.Reason.BEFORE_UPGRADE);
            assertThat(backup.madeBy()).contains("alex");
            assertThat(backup.then().version()).isEqualTo(OLD);
        });
        assertThat(list(server).newer()).isEmpty();
        await(() -> !changes.isTrying(server));
    }

    @Test
    void aServerThatDoesNotStartWithTheNewVersionGoesBackOnItsOwn() {
        ServerId server = playedServer(ServerKind.VANILLA);
        ground.stop(server);
        ground.runtime.now = Playground.START.plus(Duration.ofHours(1));
        upgrades.upgrade(ground.alex, server, NEW, false);
        await(() -> ground.state(server) == ServerState.STARTING);
        assertThat(file(server, "server.jar")).isEqualTo("the program of 26.4.1");
        ground.folders.write(server, "world/level.dat", "a broken castle");

        crash(server, "[12:00:00] [Server thread/ERROR]: Encountered an unexpected exception");
        ground.getOnline(server);

        assertThat(server(server).version()).isEqualTo(OLD);
        assertThat(server(server).java()).isEqualTo(8);
        assertThat(file(server, "server.jar")).isEqualTo("the program of 1.21.8");
        assertThat(file(server, "world/level.dat")).isEqualTo("the castle");
        Upgrades after = list(server);
        assertThat(after.setback()).contains(
                new UpgradeSetback(NEW, new Setback(ErrorCode.SERVER_CRASHED, true, List.of())));
        assertThat(after.last()).isEmpty();
        assertThat(watch.attention()).extracting(Attention::kind, Attention::version)
                .containsExactly(tuple(Kind.UPGRADE_SET_BACK, Optional.of(NEW)));

        ground.restart(server);
        assertThat(server(server).version()).isEqualTo(OLD);
        assertThat(list(server).setback()).isPresent();
        upgrade(server, false);
        ground.getOnline(server);
        assertThat(server(server).version()).isEqualTo(NEW);
        await(() -> list(server).setback().isEmpty());
    }

    @Test
    void whatIsMissingCanStayBehindAndFollowsLater() {
        catalog.offers("core", 1);
        catalog.offers("backpacks", 1, "core");
        catalog.offers("maps", 1);
        catalog.offers("voice", 1);
        ServerId server = playedServer(ServerKind.FABRIC, "backpacks", "maps", "voice");
        ground.folders.write(server, "mods/own.jar", "own work");
        catalog.offersNothingFor(NEW, "core");
        catalog.offersNothingFor(NEW, "voice");

        UpgradeCheck check = upgrades.check(ground.alex, server, NEW);
        assertThat(check.isReady()).isFalse();
        assertThat(check.mods()).extracting(fit -> fit.mod().name(), ModFit::fit, ModFit::others).containsExactly(
                tuple("own work", Fit.UNKNOWN, List.of()),
                tuple("The backpacks", Fit.NEEDS_OTHERS, List.of("The core")),
                tuple("The core", Fit.NO_VERSION, List.of()), tuple("The maps", Fit.READY, List.of()),
                tuple("The voice", Fit.NO_VERSION, List.of()));
        assertRefused(ErrorCode.UPGRADE_NOT_READY, () -> upgrades.upgrade(ground.alex, server, NEW, false));
        upgrade(server, true);
        ground.getOnline(server);

        assertThat(file(server, "mods/own.jar")).isEqualTo("own work");
        assertThat(file(server, "mods/maps-1.jar")).isEqualTo("maps 1");
        assertThat(file(server, "mods/voice-1.jar.disabled")).isEqualTo("voice 1");
        assertThat(file(server, "mods/backpacks-1.jar.disabled")).isEqualTo("backpacks 1");
        assertThat(mod(server, "voice").mod().outdated()).isTrue();

        // As soon as there are versions for them, they are updates like any other, and come back.
        catalog.offersFor(NEW, catalog.offers("core", 2));
        catalog.offersFor(NEW, catalog.offers("backpacks", 2, "core"));
        look(JobKind.LOOK_FOR_UPDATES, Optional.of(server));
        mods.update(ground.alex, server, mod(server, "backpacks").id());
        ground.restart(server);
        assertThat(file(server, "mods/backpacks-2.jar")).isEqualTo("backpacks 2");
        assertThat(file(server, "mods/core-2.jar")).isEqualTo("core 2");
        assertThat(mod(server, "backpacks").mod().outdated()).isFalse();
        assertThat(file(server, "mods/voice-1.jar.disabled")).isEqualTo("voice 1");
    }

    @Test
    void whatDoesNotGetAlongAnymoreIsNamed() {
        catalog.offers("light", 1);
        catalog.offers("shadow", 1);
        ServerId server = playedServer(ServerKind.FABRIC, "light", "shadow");
        catalog.offersFor(NEW, catalog.offers("shadow", 2, Friends.NEED_IT, List.of(), List.of("light")));
        // Something it needs from now on is not ready itself.
        catalog.offersFor("26.4", catalog.offers("shadow", 3, "made up"));

        assertThat(upgrades.check(ground.alex, server, NEW).missing()).extracting(fit -> fit.mod().name(), ModFit::fit,
                ModFit::others).containsExactly(tuple("The light", Fit.CONFLICT, List.of("The shadow")));
        assertThat(upgrades.check(ground.alex, server, "26.4").missing()).extracting(fit -> fit.mod().name(), ModFit::fit)
                .containsExactly(tuple("The shadow", Fit.NO_VERSION));
    }

    @Test
    void anUpgradeCanBeUndoneAndSaysHowMuchGetsLost() {
        ServerId server = playedServer(ServerKind.VANILLA);
        assertRefused(ErrorCode.UPGRADE_NOT_FOUND, () -> upgrades.undo(ground.alex, server));
        ground.print(server, "mika joined the game");
        await(() -> !ground.fleet.now(server).status().players().isEmpty());
        ground.runtime.now = Playground.START.plus(Duration.ofHours(1));
        ground.print(server, "mika left the game");
        await(() -> ground.fleet.now(server).status().players().isEmpty());
        assertThat(server(server).played()).isEqualTo(Duration.ofHours(1));
        upgrade(server, false);
        ground.getOnline(server);

        ground.print(server, "mika joined the game");
        await(() -> !ground.fleet.now(server).status().players().isEmpty());
        ground.runtime.now = Playground.START.plus(Duration.ofHours(3));
        ground.print(server, "sofie joined the game");
        await(() -> ground.fleet.now(server).status().players().size() == 2);
        ground.runtime.now = Playground.START.plus(Duration.ofHours(4));
        assertThat(list(server).last()).get().satisfies(last -> {
            assertThat(last.from()).isEqualTo(OLD);
            assertThat(last.by()).contains("alex");
            assertThat(last.played()).isEqualTo(Duration.ofHours(3));
        });

        ground.folders.write(server, "world/level.dat", "a bigger castle");
        upgrades.undo(ground.alex, server);
        await(() -> vault.runner.running().isEmpty());
        ground.getOnline(server);
        assertThat(server(server).version()).isEqualTo(OLD);
        assertThat(server(server).java()).isEqualTo(8);
        assertThat(file(server, "world/level.dat")).isEqualTo("the castle");
        assertThat(list(server).last()).isEmpty();

        // The state with the new version was saved as well.
        vault.goBack(server, vault.backups(server).getFirst());
        await(() -> vault.runner.running().isEmpty());
        ground.getOnline(server);
        assertThat(server(server).version()).isEqualTo(NEW);
        assertThat(file(server, "server.jar")).isEqualTo("the program of 26.4.1");
        assertThat(file(server, "world/level.dat")).isEqualTo("a bigger castle");
    }

    @Test
    void anUpgradeThatNobodySawTheEndOfIsDoneAgainFromTheBeginning() {
        catalog.offers("backpacks", 1);
        catalog.offers("maps", 1);
        ServerId server = playedServer(ServerKind.FABRIC, "backpacks");
        // Only fits the version from before, so it must not be used for the new one, but waits again after going back.
        mods.add(ground.alex, server, "maps");
        catalog.offersFor(NEW, catalog.offers("backpacks", 2));
        upgrade(server, false);
        ground.folders.write(server, "world/level.dat", "half a castle");
        ground.stop(server);
        ground.releases.versions = List.of("26.5", NEW, OLD);
        assertRefused(ErrorCode.UPGRADE_UNFINISHED, () -> upgrades.upgrade(ground.alex, server, "26.5", false));

        ground.letStart(server);
        assertThat(file(server, "world/level.dat")).isEqualTo("the castle");
        assertThat(server(server).version()).isEqualTo(NEW);
        assertThat(file(server, "mods/backpacks-2.jar")).isEqualTo("backpacks 2");
        assertThat(file(server, "mods/maps-1.jar")).isEqualTo("maps 1");

        crash(server, "[12:00:00] [main/ERROR]: Incompatible mods found!", "More details:", "\t - It is broken");
        ground.getOnline(server);
        assertThat(server(server).version()).isEqualTo(OLD);
        assertThat(file(server, "mods/backpacks-1.jar")).isEqualTo("backpacks 1");
        assertThat(file(server, "mods/maps-1.jar")).isEqualTo("nothing");
        assertThat(mod(server, "maps").waiting()).contains(ModNow.Waiting.ADD);
        assertThat(list(server).setback()).contains(
                new UpgradeSetback(NEW, new Setback(ErrorCode.MODS_KEEP_IT_DOWN, true, List.of("It is broken"))));
        assertThat(mods.list(ground.alex, server).setback()).isEmpty();
    }

    @Test
    void withoutADownloadTheServerKeepsItsVersion() {
        catalog.offers("backpacks", 1);
        ServerId server = playedServer(ServerKind.FABRIC, "backpacks");
        catalog.offersFor(NEW, catalog.offers("backpacks", 2));
        catalog.downloadsFail = true;
        upgrade(server, false);
        ground.getOnline(server);

        assertThat(server(server).version()).isEqualTo(OLD);
        assertThat(file(server, "original.jar")).isEqualTo("the program of 1.21.8");
        assertThat(list(server).setback()).contains(
                new UpgradeSetback(NEW, new Setback(ErrorCode.DOWNLOAD_FAILED, false, List.of())));
        catalog.downloadsFail = false;
        ground.restart(server);
        assertThat(server(server).version()).isEqualTo(OLD);

        ground.folders.breaksWhileFinishing = true;
        upgrades.upgrade(ground.alex, server, NEW, false);
        await(() -> ground.state(server) == ServerState.FAILED);
        ground.folders.breaksWhileFinishing = false;
        ground.start(server);
        assertThat(server(server).version()).isEqualTo(NEW);
    }

    @Test
    void settingsThatBecameGameRulesComeAlong() {
        GameRules rules = new GameRules(ground.fleet, worlds);
        ground.fleet.listen(rules);
        ManageSettings settings = new ManageSettings(ground.fleet, ground.runtime, ground.properties, ground.control, rules,
                shelf, new NoHistory(), ground.diary, () -> ground.runtime.now);
        ServerId server = playedServer(ServerKind.VANILLA);
        settings.change(ground.alex, server, Setting.PVP, "false");
        settings.change(ground.alex, server, Setting.COMMAND_BLOCKS, "true");
        ground.folders.write(server, "world-north/level.dat", "another world");
        ground.restart(server);

        upgrade(server, false);
        ground.getOnline(server);

        await(() -> ground.typed(server).containsAll(List.of("gamerule pvp false", "gamerule command_blocks_work true",
                "gamerule spawn_monsters true")));
        assertThat(ground.typed(server)).doesNotContain("gamerule keep_inventory false");
        assertThat(worlds.note(server, "world-north", WorldShelf.WAITING_RULE + Setting.PVP)).contains("false");
    }

    @Test
    void chunkyardLooksForNewVersionsAndSaysWhatTheyWaitFor() {
        ServerId normal = ground.onlineServer(OLD);
        ServerId newest = ground.onlineServer(NEW);
        ServerId plugins = playedServer(ServerKind.PAPER);
        catalog.offers("maps", 1);
        ServerId modded = playedServer(ServerKind.FABRIC, "maps");
        catalog.offersNothingFor(NEW, "maps");
        catalog.offersNothingFor("26.4", "maps");
        FakeSoftware.versions = Set.of(OLD);
        assertThat(watch.attention()).isEmpty();
        assertThat(watch.tasks(List.of())).singleElement()
                .satisfies(task -> assertThat(task.next().orElseThrow()).isBefore(ground.runtime.now));
        look(JobKind.LOOK_FOR_VERSIONS, Optional.empty());

        assertThat(watch.attention())
                .extracting(one -> one.server().orElseThrow(), Attention::kind, Attention::count, Attention::version)
                .containsExactly(tuple(normal, Kind.UPGRADE_READY, 0, Optional.of(NEW)),
                        tuple(plugins, Kind.UPGRADE_WAITING, 0, Optional.of(NEW)),
                        tuple(modded, Kind.UPGRADE_WAITING, 0, Optional.of(NEW)));
        assertThat(vault.jobs.ended(1).getFirst().end().orElseThrow().result().updates()).isEqualTo(3);
        assertThat(watch.tasks(List.of())).singleElement()
                .satisfies(task -> assertThat(task.next()).contains(ground.runtime.now.plus(Duration.ofHours(6))));
        assertThat(list(newest).next()).isEmpty();
        assertRefused(ErrorCode.UPGRADE_NOT_READY, () -> upgrades.upgrade(ground.alex, plugins, NEW, true));

        // The newest one is not always the first that is ready.
        FakeSoftware.versions = Set.of(OLD, "26.4", NEW);
        look(JobKind.LOOK_FOR_VERSIONS, Optional.empty());
        assertThat(list(modded).next()).get().extracting(NextVersion::version, NextVersion::missing)
                .containsExactly(NEW, 1);
        catalog.offersFor("26.4", catalog.offers("maps", 2));
        look(JobKind.LOOK_FOR_VERSIONS, Optional.empty());
        assertThat(list(modded).next()).get().extracting(NextVersion::version, NextVersion::isReady)
                .containsExactly("26.4", true);

        // Somebody has a look before Chunkyard does.
        catalog.offersNothingFor("26.4", "maps");
        upgrades.check(ground.alex, modded, "26.4");
        assertThat(list(modded).next()).get().extracting(NextVersion::isReady).isEqualTo(false);
    }

    @Test
    void whoeverDoesNotWantAVersionIsNotToldAgain() {
        ServerId server = ground.onlineServer(OLD);
        assertThat(list(server).next()).get().extracting(NextVersion::version).isEqualTo(NEW);
        assertThat(watch.attention()).hasSize(1);

        assertThat(upgrades.remind(ground.alex, server, NEW, false).reminder()).isFalse();
        look(JobKind.LOOK_FOR_VERSIONS, Optional.empty());
        assertThat(watch.attention()).isEmpty();
        assertThat(list(server).next()).isPresent();

        ground.releases.versions = List.of("26.5", NEW, "26.4", OLD);
        look(JobKind.LOOK_FOR_VERSIONS, Optional.empty());
        assertThat(watch.attention()).extracting(Attention::version).containsExactly(Optional.of("26.5"));
        upgrades.remind(ground.alex, server, "26.5", false);
        assertThat(upgrades.remind(ground.alex, server, "26.5", true).reminder()).isTrue();
        assertThat(watch.attention()).hasSize(1);
    }

    @Test
    void anUpgradeNeedsRoomForItsBackup() {
        ServerId server = playedServer(ServerKind.VANILLA);
        ground.folders.freeSpace = 1000;

        UpgradeCheck check = upgrades.check(ground.alex, server, NEW);

        assertThat(check.hasRoom()).isFalse();
        assertThat(check.isReady()).isTrue();
        assertRefused(ErrorCode.DISK_FULL, () -> upgrades.upgrade(ground.alex, server, NEW, true));
        assertThat(ground.state(server)).isEqualTo(ServerState.ONLINE);
    }

    @Test
    void onlyOneUpgradeAtATime() {
        ServerId server = playedServer(ServerKind.VANILLA);
        // The backup before the upgrade takes as long as this test likes.
        var goOn = new CountDownLatch(1);
        ground.folders.beforeOpening = path -> {
            try {
                goOn.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        upgrades.upgrade(ground.alex, server, NEW, false);

        assertRefused(ErrorCode.SERVER_BUSY, () -> upgrades.upgrade(ground.alex, server, "26.4", false));
        await(() -> ground.state(server) == ServerState.PREPARING);
        assertRefused(ErrorCode.SERVER_BUSY, () -> upgrades.upgrade(ground.alex, server, "26.4", false));
        goOn.countDown();
        await(() -> server(server).version().equals(NEW));
    }

    @Test
    void theStepsSayWhichVersionTheyAreFor() {
        ServerId server = playedServer(ServerKind.VANILLA);
        var steps = new CopyOnWriteArrayList<Step>();
        new ViewServers(ground.fleet, ground.access).watch(ground.alex, Optional.empty(), new ServerWatcher() {
            @Override
            public void changed(ServerNow now) {
                now.status().step().ifPresent(steps::add);
            }

            @Override
            public void gone(ServerId server) {
            }

            @Override
            public void console(List<LogLine> lines) {
            }

            @Override
            public void line(LogLine line) {
            }
        });

        upgrade(server, false);

        assertThat(steps).extracting(Step::what).startsWith(Step.What.BACK_UP).contains(Step.What.CHANGE);
        assertThat(steps).filteredOn(step -> step.what() == Step.What.BACK_UP || step.what() == Step.What.CHANGE)
                .extracting(Step::version).containsOnly(Optional.of(NEW));
    }

    @Test
    void friendsCanJoinWithEveryVersionThatSpeaksTheSameLanguage() {
        ground.releases.protocols = Map.of("26.4", 7, NEW, 7, OLD, 5, "1.21.7", 5);
        ServerId server = ground.onlineServer(OLD);
        assertThat(list(server).friends()).containsExactly(OLD);

        look(JobKind.LOOK_FOR_VERSIONS, Optional.empty());
        assertThat(list(server).friends()).containsExactly(OLD, "1.21.7");
        ground.releases.offline = true;
        friends.online(server(server));
        ground.releases.offline = false;
        assertThat(friends.of(server(server))).containsExactly(OLD, "1.21.7");
        assertThat(friends.of(server(ground.newServer(ServerKind.FABRIC, OLD)))).containsExactly(OLD);
    }

    @Test
    void onlyAnAdminChoosesTheVersion() {
        ServerId server = ground.onlineServer(OLD);

        assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> upgrades.list(ground.robin, server));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> upgrades.check(ground.robin, server, NEW));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> upgrades.upgrade(ground.robin, server, NEW, false));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> upgrades.undo(ground.robin, server));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> upgrades.remind(ground.robin, server, NEW, false));
        for (String version : List.of("1.21.7", OLD, "26.5-snapshot-1", "made up")) {
            assertRefused(ErrorCode.VERSION_UNKNOWN, () -> upgrades.check(ground.alex, server, version));
            assertRefused(ErrorCode.VERSION_UNKNOWN, () -> upgrades.upgrade(ground.alex, server, version, true));
        }
    }

    private static final class NoHistory implements SettingChanges {

        @Override
        public void add(ServerId server, SettingChange change) {
        }

        @Override
        public List<SettingChange> of(ServerId server, int most) {
            return List.of();
        }
    }
}
