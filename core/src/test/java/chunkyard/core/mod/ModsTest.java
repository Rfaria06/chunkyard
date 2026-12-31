package chunkyard.core.mod;

import static chunkyard.core.Playground.assertRefused;
import static chunkyard.core.Playground.await;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.backup.Attention;
import chunkyard.core.backup.Backup;
import chunkyard.core.backup.BackupTestVault;
import chunkyard.core.backup.BackupVault;
import chunkyard.core.backup.InMemoryStorage;
import chunkyard.core.backup.SafetyNet;
import chunkyard.core.job.JobKind;
import chunkyard.core.mod.ModNow.Waiting;
import chunkyard.core.mod.port.JarReader;
import chunkyard.core.server.FakeSoftware;
import chunkyard.core.server.JoinKey;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.StartChanges;
import chunkyard.core.server.port.ServerRuntime.RunEnd;
import chunkyard.core.setting.SettingMove;
import chunkyard.core.world.WorldShelf;

class ModsTest {

    private static final ModpackCatalogs NO_MODPACKS = new ModpackCatalogs(List.of());

    private final FakeCatalog catalog = new FakeCatalog();
    private final ModCatalogs sources = new ModCatalogs(List.of(catalog));
    private ModShelf shelf;
    private WorldShelf worlds;
    private BackupVault backups;
    private final Playground ground = new Playground(this::changes);
    private final BackupTestVault vault = new BackupTestVault(ground, backups, worlds, ZoneOffset.UTC);
    private final ModUpdates updates = new ModUpdates(ground.fleet, vault.jobs, shelf, sources, ground.programs,
            new ModpackNews(shelf, NO_MODPACKS, ground.folders), () -> ground.runtime.now);
    private final ManageMods mods = new ManageMods(ground.fleet, shelf, sources, ground.programs, ground.runtime,
            ground.diary);

    ModsTest() {
        updates.teach(vault.runner);
    }

    private StartChanges changes(Playground ground) {
        shelf = new ModShelf(ground.folders, sources, new Labels());
        worlds = new WorldShelf(ground.folders, ground.properties);
        backups = new BackupVault(new InMemoryStorage(), ground.folders);
        return new ModChanges(shelf, sources, ground.programs, ground.folders,
                new SafetyNet(backups, worlds, ground.programs, () -> ground.runtime.now), worlds,
                new SettingMove(ground.properties, worlds), new ModpackInstaller(NO_MODPACKS, sources, shelf,
                        ground.programs, ground.folders, worlds), ground.diary, () -> ground.runtime.now);
    }

    /** Everything is a mod except for what says that it is not. */
    private static final class Labels implements JarReader {
        @Override
        public Optional<Label> read(ServerKind kind, InputStream jar) throws IOException {
            String content = new String(jar.readAllBytes(), StandardCharsets.UTF_8);
            return content.startsWith("no mod") ? Optional.empty()
                    : Optional.of(new Label("", "Label of " + content, "?", Friends.NEED_IT));
        }
    }

    @AfterEach
    void close() {
        ground.close();
    }

    private ServerId playedServer() {
        ServerId server = ground.newServer(ServerKind.FABRIC, "26.4.1");
        ground.getOnline(server);
        ground.folders.write(server, "world/level.dat", "the castle");
        return server;
    }

    private void install(ServerId server, String... projects) {
        for (String project : projects) {
            mods.add(ground.alex, server, project);
        }
        ground.restart(server);
    }

    private List<ModNow> list(ServerId server) {
        return mods.list(ground.alex, server).mods();
    }

    private ModId id(ServerId server, String project) {
        return list(server).stream().filter(now -> now.mod().is(project)).findFirst().orElseThrow().id();
    }

    private String file(ServerId server, String path) {
        return ground.folders.read(server, path).orElse("nothing");
    }

    private void look(ServerId server) {
        vault.runner.start(JobKind.LOOK_FOR_UPDATES, Optional.of(server), Optional.empty(), Optional.empty());
        await(() -> vault.runner.running().isEmpty());
    }

    @Test
    void aModComesWithEverythingItNeedsAfterTheNextStart() {
        ServerId server = playedServer();
        catalog.offers("backpacks", 1, "library");
        catalog.offers("library", 1, "core");
        catalog.offers("core", 1, "library");

        assertThat(mods.check(ground.alex, server, "backpacks").brings()).containsExactly("The library", "The core");
        assertThat(list(server)).isEmpty();
        mods.add(ground.alex, server, "backpacks");

        assertThat(list(server)).extracting(ModNow::waiting).containsOnly(Optional.of(Waiting.ADD)).hasSize(3);
        assertThat(mods.search(ground.alex, server, Source.MODRINTH, "back", 0)).singleElement()
                .extracting(ManageMods.Found::there).isEqualTo(true);
        assertThat(ground.folders.contains(server, "mods")).isFalse();
        ground.restart(server);

        assertThat(file(server, "mods/backpacks-1.jar")).isEqualTo("backpacks 1");
        assertThat(file(server, "mods/library-1.jar")).isEqualTo("library 1");
        assertThat(list(server)).extracting(now -> now.mod().name(), ModNow::waiting, ModNow::neededBy).containsExactly(
                tuple("The backpacks", Optional.empty(), List.of()),
                tuple("The core", Optional.empty(), List.of("The library")),
                tuple("The library", Optional.empty(), List.of("The backpacks", "The core")));
        assertThat(mods.list(ground.alex, server).waiting()).isFalse();
        assertThat(vault.backups(server)).singleElement().satisfies(backup -> {
            assertThat(backup.reason()).isEqualTo(Backup.Reason.BEFORE_CHANGING_MODS);
            assertThat(backup.madeBy()).contains("alex");
        });
    }

    @Test
    void aServerThatDoesNotStartWithItsChangesGoesBackOnItsOwn() {
        ServerId server = playedServer();
        catalog.offers("backpacks", 1);
        install(server, "backpacks");
        catalog.offers("backpacks", 2);
        look(server);
        mods.updateAll(ground.alex, server);
        ground.stop(server);
        ground.letStart(server);
        assertThat(file(server, "mods/backpacks-2.jar")).isEqualTo("backpacks 2");
        assertThat(file(server, "mods/backpacks-1.jar")).isEqualTo("nothing");
        var broken = ground.runtime.runs.get(server);
        ground.folders.write(server, "world/level.dat", "a broken castle");

        broken.prints("[12:00:00] [main/ERROR]: Incompatible mods found!",
                "net.fabricmc.loader.impl.FormattedException: Some of your mods are incompatible",
                "A potential solution has been determined, this may resolve your problem:",
                "\t - Install library, any version.", "More details:",
                "\t - Mod 'The backpacks' (backpacks) 2 requires any version of library, which is missing!",
                "\tat net.fabricmc.loader.impl.FormattedException.ofLocalized(FormattedException.java:51)");
        broken.end(RunEnd.FAILED);
        await(() -> ground.runtime.runs.get(server) != broken);
        ground.getOnline(server);

        assertThat(file(server, "mods/backpacks-1.jar")).isEqualTo("backpacks 1");
        assertThat(file(server, "mods/backpacks-2.jar")).isEqualTo("nothing");
        assertThat(file(server, "world/level.dat")).isEqualTo("the castle");
        ModList after = mods.list(ground.alex, server);
        assertThat(after.setback()).contains(new Setback(ErrorCode.MODS_KEEP_IT_DOWN, true,
                List.of("Mod 'The backpacks' (backpacks) 2 requires any version of library, which is missing!")));
        assertThat(after.stopped()).isTrue();
        assertThat(after.mods()).singleElement().extracting(ModNow::waiting).isEqualTo(Optional.of(Waiting.UPDATE));
        assertThat(updates.attention()).extracting(Attention::kind).containsExactly(Attention.Kind.MODS_SET_BACK);

        ground.restart(server);
        assertThat(file(server, "mods/backpacks-1.jar")).isEqualTo("backpacks 1");
        mods.tryAgain(ground.alex, server);
        ground.restart(server);
        assertThat(file(server, "mods/backpacks-2.jar")).isEqualTo("backpacks 2");
        assertThat(mods.list(ground.alex, server).setback()).isEmpty();
    }

    @Test
    void theFirstStartKeepsItsModsEvenIfTheyDoNotWork() {
        ServerId server = ground.newServer(ServerKind.FABRIC, "26.4.1");
        ground.getOnline(server);
        ground.stop(server);
        catalog.offers("backpacks", 1);
        mods.add(ground.alex, server, "backpacks");
        ground.letStart(server);

        ground.runtime.runs.get(server).prints("[12:00:00] [main/ERROR]: Incompatible mods found!", "More details:",
                "\t - It is broken");
        ground.runtime.runs.get(server).end(RunEnd.FAILED);
        await(() -> ground.state(server) == ServerState.FAILED);

        assertThat(ground.fleet.now(server).status().problem()).contains(ErrorCode.MODS_KEEP_IT_DOWN);
        assertThat(file(server, "mods/backpacks-1.jar")).isEqualTo("backpacks 1");
        assertThat(vault.backups(server)).isEmpty();
        assertThat(mods.list(ground.alex, server).setback()).get().extracting(Setback::said)
                .isEqualTo(List.of("It is broken"));
        mods.remove(ground.alex, server, id(server, "backpacks"));
        ground.start(server);
        assertThat(file(server, "mods/backpacks-1.jar")).isEqualTo("nothing");
    }

    @Test
    void aStartThatNobodySawTheEndOfIsDoneAgainFromTheBeginning() {
        ServerId server = playedServer();
        catalog.offers("backpacks", 1);
        mods.add(ground.alex, server, "backpacks");
        ground.stop(server);
        ground.letStart(server);
        ground.folders.write(server, "world/level.dat", "half a castle");
        ground.stop(server);

        // Somebody wants more before it is clear what comes of the first change.
        catalog.offers("maps", 1);
        mods.add(ground.alex, server, "maps");
        ground.start(server);

        assertThat(file(server, "world/level.dat")).isEqualTo("the castle");
        assertThat(list(server)).extracting(now -> now.mod().file(), ModNow::waiting).containsExactly(
                tuple("backpacks-1.jar", Optional.empty()), tuple("maps-1.jar", Optional.empty()));
    }

    @Test
    void aServerWhoseBackupIsGoneGoesOnWithWhatItHas() {
        ServerId server = playedServer();
        catalog.offers("backpacks", 1);
        mods.add(ground.alex, server, "backpacks");
        ground.stop(server);
        ground.letStart(server);
        ground.stop(server);
        vault.delete(server, vault.backups(server).getFirst());

        ground.start(server);

        assertThat(list(server)).singleElement().extracting(ModNow::waiting).isEqualTo(Optional.empty());
        ground.restart(server);
        assertThat(mods.list(ground.alex, server).setback()).isEmpty();
    }

    @Test
    void withoutADownloadTheServerStartsAsItWas() {
        ServerId server = playedServer();
        catalog.offers("backpacks", 1);
        mods.add(ground.alex, server, "backpacks");
        catalog.downloadsFail = true;
        ground.restart(server);

        assertThat(ground.folders.contains(server, "mods")).isFalse();
        assertThat(mods.list(ground.alex, server).setback())
                .contains(new Setback(ErrorCode.DOWNLOAD_FAILED, false, List.of()));
        catalog.downloadsFail = false;
        ground.restart(server);
        assertThat(file(server, "mods/backpacks-1.jar")).isEqualTo("backpacks 1");
        assertThat(mods.list(ground.alex, server).setback()).isEmpty();
    }

    @Test
    void whatNobodyNeedsAnymoreGoesAsWell() {
        ServerId server = playedServer();
        catalog.offers("backpacks", 1, "library");
        catalog.offers("library", 1, "core");
        catalog.offers("core", 1);
        catalog.offers("maps", 1, "core");
        install(server, "backpacks", "maps");

        assertRefused(ErrorCode.MOD_NEEDED, () -> mods.remove(ground.alex, server, id(server, "library")));
        assertRefused(ErrorCode.MOD_NEEDED, () -> mods.turn(ground.alex, server, id(server, "core"), false));
        mods.remove(ground.alex, server, id(server, "backpacks"));
        assertThat(list(server)).extracting(now -> now.mod().name(), ModNow::waiting).containsExactly(
                tuple("The backpacks", Optional.of(Waiting.REMOVE)), tuple("The core", Optional.empty()),
                tuple("The library", Optional.of(Waiting.REMOVE)), tuple("The maps", Optional.empty()));

        mods.leave(ground.alex, server, id(server, "backpacks"));
        assertThat(mods.list(ground.alex, server).waiting()).isFalse();
        mods.remove(ground.alex, server, id(server, "backpacks"));
        ground.restart(server);
        assertThat(list(server)).extracting(now -> now.mod().file()).containsExactly("core-1.jar", "maps-1.jar");
    }

    @Test
    void aModThatIsNotWantedAfterAllLeavesNothingBehind() {
        ServerId server = playedServer();
        catalog.offers("backpacks", 1, "library");
        catalog.offers("library", 1);
        mods.add(ground.alex, server, "backpacks");

        assertRefused(ErrorCode.MOD_NEEDED, () -> mods.leave(ground.alex, server, id(server, "library")));
        mods.leave(ground.alex, server, id(server, "backpacks"));

        assertThat(list(server)).isEmpty();
        assertThat(mods.list(ground.alex, server).waiting()).isFalse();
    }

    @Test
    void aModCanBeTurnedOffAndOnAgain() {
        ServerId server = playedServer();
        catalog.offers("backpacks", 1, "library");
        catalog.offers("library", 1);
        install(server, "backpacks");

        mods.turn(ground.alex, server, id(server, "backpacks"), false);
        mods.turn(ground.alex, server, id(server, "library"), false);
        catalog.offline = true;
        ground.restart(server);
        assertThat(file(server, "mods/backpacks-1.jar.disabled")).isEqualTo("backpacks 1");
        assertThat(file(server, "mods/backpacks-1.jar")).isEqualTo("nothing");
        assertThat(list(server)).extracting(now -> now.mod().on()).containsOnly(false);

        mods.turn(ground.alex, server, id(server, "backpacks"), true);
        assertThat(list(server)).extracting(ModNow::waiting).containsOnly(Optional.of(Waiting.TURN_ON)).hasSize(2);
        ground.restart(server);
        assertThat(file(server, "mods/library-1.jar")).isEqualTo("library 1");
    }

    @Test
    void whatDoesNotFitTogetherIsNamedBefore() {
        ServerId server = playedServer();
        catalog.offers("light", 1);
        install(server, "light");
        catalog.offers("shadow", 1, Friends.NEED_IT, List.of(), List.of("light"));
        catalog.offers("minimap", 1, Friends.ONLY_THEY_USE_IT, List.of(), List.of());

        assertThat(mods.check(ground.alex, server, "shadow").conflicts()).containsExactly("The light");
        assertRefused(ErrorCode.MOD_CONFLICT, () -> mods.add(ground.alex, server, "shadow"));
        assertRefused(ErrorCode.MOD_ONLY_FOR_PLAYERS, () -> mods.add(ground.alex, server, "minimap"));
        assertRefused(ErrorCode.MOD_NOT_READY, () -> mods.add(ground.alex, server, "made up"));
        assertThat(mods.list(ground.alex, server).waiting()).isFalse();

        // An update that would not get along with the others is not even offered.
        mods.remove(ground.alex, server, id(server, "light"));
        mods.add(ground.alex, server, "shadow");
        ground.restart(server);
        catalog.offers("maps", 1);
        install(server, "maps");
        catalog.offers("maps", 2, Friends.NEED_IT, List.of(), List.of("shadow"));
        look(server);
        assertThat(list(server)).extracting(ModNow::update).containsOnly(Optional.empty());
    }

    @Test
    void updatesAreFoundAndMadeTogether() {
        ServerId server = playedServer();
        catalog.offers("backpacks", 1);
        catalog.offers("maps", 1);
        catalog.offers("furniture", 1);
        install(server, "backpacks", "maps", "furniture");
        assertThat(updates.tasks(List.of())).singleElement()
                .satisfies(task -> assertThat(task.next().orElseThrow()).isBefore(ground.runtime.now));
        catalog.offers("backpacks", 2, "library");
        catalog.offers("library", 1);
        catalog.offers("maps", 2, "not ready yet");
        FakeSoftware.build = "2";
        look(server);

        assertThat(updates.attention()).singleElement().extracting(Attention::count).isEqualTo(3);
        assertThat(updates.tasks(List.of())).singleElement()
                .satisfies(task -> assertThat(task.next()).contains(ground.runtime.now.plus(Duration.ofHours(6))));
        assertThat(mods.news(ground.alex, server, id(server, "backpacks"))).isEqualTo("What is new in backpacks-2");
        assertThat(mods.list(ground.alex, server).newBuild()).contains(new ModList.NewBuild("2", false));
        assertRefused(ErrorCode.MOD_NOT_READY, () -> mods.update(ground.alex, server, id(server, "maps")));

        mods.updateAll(ground.alex, server);
        assertThat(list(server)).extracting(now -> now.mod().name(), ModNow::next).containsExactly(
                tuple("The backpacks", Optional.of("2")), tuple("The furniture", Optional.empty()),
                tuple("The maps", Optional.empty()), tuple("The library", Optional.empty()));
        ground.restart(server);

        assertThat(list(server)).extracting(now -> now.mod().file())
                .containsExactly("backpacks-2.jar", "furniture-1.jar", "library-1.jar", "maps-1.jar");
        assertThat(mods.list(ground.alex, server).build()).contains("2");
        assertThat(ground.folders.contains(server, "libraries/library-1.jar")).isFalse();
        assertThat(updates.attention()).singleElement().extracting(Attention::count).isEqualTo(1);
    }

    @Test
    void friendsGetEverythingTheyNeedInOnePack() throws IOException {
        ServerId server = playedServer();
        List<Pack> packs = new ArrayList<>();
        OpenPack open = new OpenPack(ground.fleet, shelf, ground.programs, ground.folders, NO_MODPACKS,
                (pack, _) -> packs.add(pack));
        JoinKey key = ground.fleet.now(server).server().joinKey();
        catalog.offers("speed", 1, Friends.NOTHING, List.of(), List.of());
        install(server, "speed");
        assertThat(open.look(key)).isEmpty();
        catalog.offers("backpacks", 1, "library");
        catalog.offers("library", 1, Friends.CAN_ADD_IT, List.of(), List.of());
        catalog.offers("voice", 1, Friends.CAN_ADD_IT, List.of(), List.of());
        catalog.offers("furniture", 1);
        install(server, "backpacks", "voice", "furniture");
        mods.turn(ground.alex, server, id(server, "furniture"), false);
        ground.restart(server);

        assertThat(open.look(key)).get().satisfies(content -> {
            assertThat(content.needed()).containsExactly("The backpacks", "The library");
            assertThat(content.extras()).containsExactly("The voice");
        });
        assertThat(list(server)).extracting(now -> now.mod().name(), ModNow::friends)
                .contains(tuple("The library", Friends.NEED_IT), tuple("The voice", Friends.CAN_ADD_IT));
        open.write(key, "play.example.com", OutputStream.nullOutputStream());
        assertThat(packs).singleElement().satisfies(pack -> {
            assertThat(pack.parts()).extracting(Pack.Part::needed).containsExactly(true, true, false);
            assertThat(pack.software()).isEqualTo("1");
            assertThat(pack.address()).isEqualTo("play.example.com");
        });
        assertRefused(ErrorCode.JOIN_LINK_UNKNOWN, () -> open.look(new JoinKey("made up")));
    }

    @Test
    void anAdminCanGiveAllModsToSomebodyElse() throws IOException {
        List<Pack> packs = new ArrayList<>();
        OpenPack open = new OpenPack(ground.fleet, shelf, ground.programs, ground.folders, NO_MODPACKS,
                (pack, out) -> packs.add(pack));
        ServerId server = playedServer();
        assertRefused(ErrorCode.MODS_IMPOSSIBLE, () -> open.requireExport(ground.alex, server));
        catalog.offers("speed", 1, Friends.NOTHING, List.of(), List.of());
        catalog.offers("backpacks", 1);
        catalog.offers("furniture", 1);
        install(server, "speed", "backpacks", "furniture");
        mods.turn(ground.alex, server, id(server, "furniture"), false);
        ground.restart(server);

        open.export(ground.alex, server, OutputStream.nullOutputStream());

        assertThat(packs).singleElement().satisfies(pack -> {
            assertThat(pack.address()).isEmpty();
            assertThat(pack.parts()).extracting(part -> part.mod().name(), Pack.Part::needed)
                    .containsExactlyInAnyOrder(tuple("The speed", false), tuple("The backpacks", true));
        });
        assertRefused(ErrorCode.ADMIN_ONLY, () -> open.requireExport(ground.robin, server));
        assertRefused(ErrorCode.MODS_IMPOSSIBLE, () -> open.requireExport(ground.alex, ground.onlineServer("26.4.1")));
    }

    @Test
    void manyModsNeedMoreMemory() {
        ServerId server = playedServer();
        assertThat(mods.list(ground.alex, server).moreMemory()).isEmpty();

        IntStream.range(0, 120).forEach(number -> ground.folders.write(server, "mods/mod-" + number + ".jar", "mod " + number));

        assertThat(mods.list(ground.alex, server).moreMemory()).hasValue(6144);
    }

    @Test
    void anUploadedFileIsRecognisedOrSaysWhatItIs() {
        ServerId server = playedServer();
        catalog.offers("backpacks", 1, "library");
        catalog.offers("library", 1);
        install(server, "backpacks");
        catalog.offers("backpacks", 2, "library");

        mods.upload(ground.alex, server, "C:\\mods\\my backpacks.jar", content("backpacks 2"));
        mods.upload(ground.alex, server, "own.jar", content("own work"));
        assertRefused(ErrorCode.MOD_FILE_WRONG, () -> mods.upload(ground.alex, server, "a.jar", content("no mod")));
        assertRefused(ErrorCode.MOD_FILE_WRONG, () -> mods.upload(ground.alex, server, "a.zip", content("own work")));
        catalog.offline = true;
        ground.restart(server);

        assertThat(file(server, "mods/my backpacks.jar")).isEqualTo("backpacks 2");
        assertThat(file(server, "mods/backpacks-1.jar")).isEqualTo("nothing");
        assertThat(list(server)).extracting(now -> now.mod().name(), now -> now.mod().release().isPresent())
                .containsExactly(tuple("Label of own work", false), tuple("The backpacks", true),
                        tuple("The library", true));
        assertThat(ground.folders.files(server)).noneMatch(file -> file.path().startsWith(".chunkyard/"));
    }

    @Test
    void anUploadedFileIsStillThereWhenSomethingElseHappensMeanwhile() {
        ServerId server = playedServer();
        catalog.offers("backpacks", 1);
        mods.add(ground.alex, server, "backpacks");
        ground.controlServer.restart(ground.alex, server);
        await(() -> ground.state(server) == ServerState.STARTING);

        catalog.meanwhile(() -> ground.getOnline(server));
        mods.upload(ground.alex, server, "first.jar", content("first work"));
        catalog.meanwhile(() -> mods.upload(ground.alex, server, "third.jar", content("third work")));
        mods.upload(ground.alex, server, "second.jar", content("second work"));
        ground.restart(server);

        assertThat(file(server, "mods/first.jar")).isEqualTo("first work");
        assertThat(file(server, "mods/second.jar")).isEqualTo("second work");
        assertThat(file(server, "mods/third.jar")).isEqualTo("third work");
        assertThat(file(server, "mods/backpacks-1.jar")).isEqualTo("backpacks 1");
        await(() -> ground.folders.files(server).stream().noneMatch(file -> file.path().startsWith(".chunkyard/")));
    }

    @Test
    void whatSomebodyPutsThereByHandIsKnownAsWell() {
        ServerId server = playedServer();
        Release release = catalog.offers("backpacks", 1);
        catalog.offline = true;
        ground.folders.write(server, "mods/renamed.jar", "backpacks 1");
        ground.folders.write(server, "mods/config/not-a-mod.jar", "something else");

        assertThat(list(server)).singleElement().extracting(now -> now.mod().name()).isEqualTo("Label of backpacks 1");
        catalog.offline = false;
        look(server);
        assertThat(list(server)).singleElement().extracting(now -> now.mod().release()).isEqualTo(Optional.of(release));

        ground.folders.write(server, "mods/renamed.jar", "own work");
        assertThat(list(server)).singleElement().extracting(now -> now.mod().name()).isEqualTo("Label of own work");
        ground.folders.delete(server, "mods/renamed.jar");
        assertThat(list(server)).isEmpty();
    }

    @Test
    void whoGoesBackInTimeGetsTheModsOfThatTimeAndNoChanges() {
        ServerId server = playedServer();
        catalog.offers("backpacks", 1);
        install(server, "backpacks");
        catalog.offers("maps", 1);
        mods.add(ground.alex, server, "maps");
        Backup before = vault.backups(server).getFirst();

        vault.goBack(server, before);
        await(() -> vault.runner.running().isEmpty());
        ground.getOnline(server);

        assertThat(list(server)).isEmpty();
        assertThat(ground.folders.contains(server, "mods")).isFalse();
    }

    @Test
    void theNormalGameTakesNoModsAndOnlyAdminsChooseThem() {
        ServerId vanilla = ground.stoppedServer("26.4.1");
        ServerId server = playedServer();
        ModId some = ModId.of("some.jar");

        assertRefused(ErrorCode.MODS_IMPOSSIBLE, () -> mods.list(ground.alex, vanilla));
        assertRefused(ErrorCode.MOD_NOT_FOUND, () -> mods.remove(ground.alex, server, some));
        assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> mods.list(ground.robin, server));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.search(ground.robin, server, Source.MODRINTH, "", 0));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.check(ground.robin, server, "backpacks"));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.add(ground.robin, server, "backpacks"));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.upload(ground.robin, server, "a.jar", content("a")));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.update(ground.robin, server, some));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.updateAll(ground.robin, server));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.updateSoftware(ground.robin, server));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.news(ground.robin, server, some));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.remove(ground.robin, server, some));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.turn(ground.robin, server, some, false));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.leave(ground.robin, server, some));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.leaveAll(ground.robin, server));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.tryAgain(ground.robin, server));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> mods.picture(ground.robin, "backpacks"));
    }

    private static InputStream content(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
