package chunkyard.core.mod;

import static chunkyard.core.Playground.assertRefused;
import static chunkyard.core.Playground.await;
import static chunkyard.core.mod.FakeCurseForge.nameOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.backup.BackupTestVault;
import chunkyard.core.backup.BackupVault;
import chunkyard.core.backup.InMemoryStorage;
import chunkyard.core.backup.SafetyNet;
import chunkyard.core.job.JobKind;
import chunkyard.core.mod.ModCheck.ByHand;
import chunkyard.core.mod.port.JarReader;
import chunkyard.core.server.JoinKey;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.StartChanges;
import chunkyard.core.server.port.ServerFolders.ServerFile;
import chunkyard.core.setting.SettingMove;
import chunkyard.core.world.WorldShelf;

/** Nothing that CurseForge says may be written down, and it does not know what else is on a server. */
class ModsFromCurseForgeTest {

    private static final ModpackCatalogs NO_MODPACKS = new ModpackCatalogs(List.of());

    private final FakeCatalog modrinth = new FakeCatalog();
    private final FakeCurseForge curseForge = new FakeCurseForge();
    private final ModCatalogs sources = new ModCatalogs(List.of(modrinth, curseForge));
    private ModShelf shelf;
    private WorldShelf worlds;
    private BackupVault backups;
    private final Playground ground = new Playground(this::changes);
    private final BackupTestVault vault = new BackupTestVault(ground, backups, worlds, ZoneOffset.UTC);
    private final ModUpdates updates = new ModUpdates(ground.fleet, vault.jobs, shelf, sources, ground.programs,
            new ModpackNews(shelf, NO_MODPACKS, ground.folders), () -> ground.runtime.now);
    private final ManageMods mods = new ManageMods(ground.fleet, shelf, sources, ground.programs, ground.runtime,
            ground.diary);
    private ServerId server;

    private StartChanges changes(Playground ground) {
        shelf = new ModShelf(ground.folders, sources, new Labels());
        worlds = new WorldShelf(ground.folders, ground.properties);
        backups = new BackupVault(new InMemoryStorage(), ground.folders);
        return new ModChanges(shelf, sources, ground.programs, ground.folders,
                new SafetyNet(backups, worlds, ground.programs, () -> ground.runtime.now), worlds,
                new SettingMove(ground.properties, worlds), new ModpackInstaller(NO_MODPACKS, sources, shelf,
                        ground.programs, ground.folders, worlds), ground.diary, () -> ground.runtime.now);
    }

    /** A file is what a server calls the mod, and then its version. */
    private static final class Labels implements JarReader {
        @Override
        public Optional<Label> read(ServerKind kind, InputStream jar) throws IOException {
            String[] content = new String(jar.readAllBytes(), StandardCharsets.UTF_8).split(" ");
            return Optional.of(new Label(content[0], "File of " + content[0], content[1], Friends.NEED_IT));
        }
    }

    @BeforeEach
    void playOnAServer() {
        updates.teach(vault.runner);
        server = ground.newServer(ServerKind.FABRIC, "26.4.1");
        ground.getOnline(server);
        ground.folders.write(server, "world/level.dat", "the castle");
    }

    @AfterEach
    void close() {
        ground.close();
    }

    private List<ModNow> list() {
        return mods.list(ground.alex, server).mods();
    }

    private ModId id(int project) {
        return list().stream().filter(now -> now.mod().is(nameOf(project))).findFirst().orElseThrow().id();
    }

    private void look() {
        vault.runner.start(JobKind.LOOK_FOR_UPDATES, Optional.of(server), Optional.empty(), Optional.empty());
        await(() -> vault.runner.running().isEmpty());
    }

    private void assertNothingSecretWasWrittenDown() {
        assertThat(ground.folders.files(server)).extracting(ServerFile::path)
                .allSatisfy(path -> assertThat(ground.folders.read(server, path).orElse("")).as(path)
                        .doesNotContain("SECRET"));
    }

    private static InputStream content(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void onlyTheNumbersOfAModAreWrittenDown() {
        curseForge.offers(100, 7, "maps 1", false, 200);
        curseForge.offers(200, 8, "library 1", false);

        mods.add(ground.alex, server, nameOf(100));

        assertThat(list()).extracting(now -> now.mod().name(), now -> now.mod().number(), ModNow::neededBy).containsExactly(
                tuple("File of maps", "1", List.of()), tuple("File of library", "1", List.of("File of maps")));
        assertNothingSecretWasWrittenDown();
        curseForge.connected = false;
        ground.restart(server);
        assertThat(ground.folders.read(server, "mods/maps-1.jar")).contains("maps 1");
        assertThat(ground.folders.read(server, "mods/library-1.jar")).contains("library 1");
        assertThat(list()).extracting(ModNow::neededBy).containsExactly(List.of("File of maps"), List.of());
        look();
        assertThat(list()).extracting(ModNow::update).containsOnly(Optional.empty());

        curseForge.connected = true;
        curseForge.offers(100, 9, "maps 2", false, 200);
        look();
        assertThat(list()).extracting(now -> now.update().map(Release::id))
                .containsExactly(Optional.empty(), Optional.of("curseforge:100:9"));
        assertThat(mods.news(ground.alex, server, id(100))).contains("curseforge:100:9");
        assertNothingSecretWasWrittenDown();
        assertThat(shelf.remembersUpdates(ground.fleet.now(server).server())).isTrue();
        assertThat(new ModShelf(ground.folders, sources, new Labels())
                .remembersUpdates(ground.fleet.now(server).server())).isFalse();
        mods.updateAll(ground.alex, server);
        ground.restart(server);
        assertThat(ground.folders.read(server, "mods/maps-2.jar")).contains("maps 2");
        assertThat(ground.folders.contains(server, "mods/maps-1.jar")).isFalse();
        assertNothingSecretWasWrittenDown();
    }

    @Test
    void theSameModFromModrinthIsEnough() {
        modrinth.offers("library", 1);
        modrinth.offers("speed", 1);
        mods.add(ground.alex, server, "library");
        ground.restart(server);
        curseForge.offers(100, 7, "maps 1", false, 200, 300);
        curseForge.offers(200, 8, "library 5", false);
        curseForge.offers(300, 9, "speed 1", false);

        mods.add(ground.alex, server, nameOf(100));

        assertThat(list()).extracting(now -> now.mod().name(), now -> now.mod().release().map(Release::project),
                ModNow::neededBy).containsExactly(
                        tuple("The library", Optional.of("library"), List.of("File of maps")),
                        tuple("File of maps", Optional.of("curseforge:100"), List.of()),
                        // Modrinth has exactly the same file.
                        tuple("The speed", Optional.of("speed"), List.of("File of maps")));
        assertRefused(ErrorCode.MOD_THERE_ALREADY, () -> mods.add(ground.alex, server, nameOf(200)));
        assertRefused(ErrorCode.MOD_NEEDED, () -> mods.remove(ground.alex, server, list().getFirst().id()));
    }

    @Test
    void whatOnlyPeopleMayDownloadIsBroughtByThem() throws IOException {
        curseForge.offers(100, 7, "maps 1", false, 200);
        curseForge.offers(200, 8, "library 1", true);

        assertRefused(ErrorCode.MOD_BY_HAND, () -> mods.add(ground.alex, server, nameOf(100)));
        assertThat(list()).isEmpty();
        assertThat(mods.check(ground.alex, server, nameOf(100)).byHand())
                .containsExactly(new ByHand("SECRET 200", "library-1.jar", "https://curse.example.com/SECRET/8"));
        assertRefused(ErrorCode.MOD_FILE_OTHER,
                () -> mods.bring(ground.alex, server, nameOf(100), content("library 7")));
        assertThat(mods.bring(ground.alex, server, nameOf(100), content("library 1")).byHand()).isEmpty();
        mods.add(ground.alex, server, nameOf(100));
        ground.restart(server);
        assertThat(ground.folders.read(server, "mods/library-1.jar")).contains("library 1");
        assertNothingSecretWasWrittenDown();

        List<Pack> packs = new ArrayList<>();
        OpenPack open = new OpenPack(ground.fleet, shelf, ground.programs, ground.folders, NO_MODPACKS,
                (pack, _) -> packs.add(pack));
        JoinKey key = ground.fleet.now(server).server().joinKey();
        assertThat(open.look(key)).get().satisfies(pack -> {
            assertThat(pack.needed()).containsExactly("File of library", "File of maps");
            assertThat(pack.hasFile()).isTrue();
            assertThat(pack.onTheirOwn()).containsExactly(
                    new OpenPack.OnTheirOwn("File of library", "https://www.curseforge.com/projects/200"));
        });
        open.write(key, "play.example.com", OutputStream.nullOutputStream());
        assertThat(packs.getFirst().parts()).extracting(part -> part.mod().name()).containsExactly("File of maps");

        curseForge.offers(200, 9, "library 2", true);
        look();
        mods.updateAll(ground.alex, server);
        assertThat(list()).extracting(ModNow::waiting).containsOnly(Optional.empty());
        assertRefused(ErrorCode.MOD_BY_HAND, () -> mods.update(ground.alex, server, id(200)));
        assertThat(mods.check(ground.alex, server, nameOf(200)).byHand()).extracting(ByHand::file)
                .containsExactly("library-2.jar");
        mods.bring(ground.alex, server, nameOf(200), content("library 2"));
        mods.update(ground.alex, server, id(200));
        ground.restart(server);
        assertThat(ground.folders.read(server, "mods/library-2.jar")).contains("library 2");
        assertThat(ground.folders.contains(server, "mods/library-1.jar")).isFalse();
    }
}
