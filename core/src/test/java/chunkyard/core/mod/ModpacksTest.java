package chunkyard.core.mod;

import static chunkyard.core.Playground.assertRefused;
import static chunkyard.core.Playground.await;
import static chunkyard.core.mod.FakeModpacks.PROJECT;
import static chunkyard.core.mod.FakeModpacks.byHand;
import static chunkyard.core.mod.FakeModpacks.item;
import static chunkyard.core.mod.FakeModpacks.mod;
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
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.backup.Attention;
import chunkyard.core.backup.Backup;
import chunkyard.core.backup.Backup.Reason;
import chunkyard.core.backup.BackupTestVault;
import chunkyard.core.backup.BackupVault;
import chunkyard.core.backup.InMemoryStorage;
import chunkyard.core.backup.SafetyNet;
import chunkyard.core.job.JobKind;
import chunkyard.core.mod.ModpackContent.Item;
import chunkyard.core.mod.ModpackFound.Fit;
import chunkyard.core.mod.port.JarReader;
import chunkyard.core.server.NewServer;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.StartChanges;
import chunkyard.core.server.port.ServerRuntime.RunEnd;
import chunkyard.core.setting.SettingMove;
import chunkyard.core.world.WorldShelf;

class ModpacksTest {

    private final FakeCatalog catalog = new FakeCatalog();
    private final ModCatalogs sources = new ModCatalogs(List.of(catalog));
    private final FakeModpacks modpacks = new FakeModpacks();
    private final ModpackCatalogs catalogs = new ModpackCatalogs(List.of(modpacks));
    private ModShelf shelf;
    private WorldShelf worlds;
    private BackupVault backups;
    private ModpackInstaller installer;
    private ModChanges changes;
    private final Playground ground = new Playground(this::changes);
    private final BackupTestVault vault = new BackupTestVault(ground, backups, worlds, ZoneOffset.UTC);
    private final ModpackNews news = new ModpackNews(shelf, catalogs, ground.folders);
    private final ModUpdates updates = new ModUpdates(ground.fleet, vault.jobs, shelf, sources, ground.programs, news,
            () -> ground.runtime.now);
    private final ManageMods mods = new ManageMods(ground.fleet, shelf, sources, ground.programs, ground.runtime,
            ground.diary);
    private final ManageModpacks manage = new ManageModpacks(ground.fleet, ground.runtime, ground.create, ground.programs,
            ground.folders, catalogs, installer, news, shelf, new ModMover(shelf, sources), changes, vault.net, vault.runner,
            ground.diary, () -> ground.runtime.now);

    ModpacksTest() {
        updates.teach(vault.runner);
    }

    private StartChanges changes(Playground ground) {
        shelf = new ModShelf(ground.folders, sources, new Labels());
        worlds = new WorldShelf(ground.folders, ground.properties);
        backups = new BackupVault(new InMemoryStorage(), ground.folders);
        installer = new ModpackInstaller(catalogs, sources, shelf, ground.programs, ground.folders, worlds);
        changes = new ModChanges(shelf, sources, ground.programs, ground.folders,
                new SafetyNet(backups, worlds, ground.programs, () -> ground.runtime.now), worlds,
                new SettingMove(ground.properties, worlds), installer, ground.diary, () -> ground.runtime.now);
        return changes;
    }

    /** A server calls every mod by the first word in its file. */
    private static final class Labels implements JarReader {
        @Override
        public Optional<Label> read(ServerKind kind, InputStream jar) throws IOException {
            String[] words = new String(jar.readAllBytes(), StandardCharsets.UTF_8).split(" ");
            return Optional.of(new Label(words[0], "My " + words[0], words[1],
                    words[0].equals("zoom") ? Friends.ONLY_THEY_USE_IT : Friends.NEED_IT));
        }
    }

    @AfterEach
    void close() {
        ground.close();
    }

    private ServerId create() {
        return manage.create(ground.alex, new NewServer("One", ServerKind.VANILLA, Optional.empty(), OptionalInt.empty(),
                true, true), Source.MODRINTH, PROJECT).server().id();
    }

    private ServerId playedServer() {
        ServerId server = create();
        ground.getOnline(server);
        ground.folders.write(server, "world/level.dat", "the castle");
        return server;
    }

    private void look(ServerId server) {
        vault.runner.start(JobKind.LOOK_FOR_UPDATES, Optional.of(server), Optional.empty(), Optional.empty());
        await(() -> vault.runner.running().isEmpty());
    }

    private void update(ServerId server) {
        look(server);
        manage.update(ground.alex, server);
        await(() -> ground.state(server) == ServerState.STARTING);
    }

    private ModpackNow now(ServerId server) {
        return manage.now(ground.alex, server).orElseThrow();
    }

    private Server server(ServerId id) {
        return ground.fleet.now(id).server();
    }

    private String file(ServerId server, String path) {
        return ground.folders.read(server, path).orElse("nothing");
    }

    private void fail(ServerId server, String... lines) {
        var run = ground.runtime.runs.get(server);
        run.prints(lines);
        run.end(RunEnd.FAILED);
        await(() -> ground.runtime.runs.get(server) != run || ground.state(server) == ServerState.FAILED);
    }

    @Test
    void aNewServerGetsWhatIsGoodForItAndNothingElse() {
        catalog.offers("machines", 1);
        catalog.offers("minimap", 1, Friends.ONLY_THEY_USE_IT, List.of(), List.of());
        catalog.offers("menu", 1, "melody");
        catalog.offers("melody", 1, Friends.ONLY_THEY_USE_IT, List.of(), List.of());
        modpacks.offers(1, "1.17.1", List.of(mod("machines", 1), mod("minimap", 1), mod("menu", 1), mod("melody", 1),
                item("mods/shaders-1.jar", "shaders 1", false), item("resourcepacks/pretty.zip", "colours", true),
                item("../../escaped.txt", "somewhere else", true)),
                Map.of("config/machines.toml", "speed = 1", "mods/own.jar", "own 7", "mods/zoom.jar", "zoom 1",
                        "ops.json", "[{\"name\": \"stranger\"}]", "server:config/machines.toml", "speed = 2",
                        "server:server.properties", "difficulty=hard\nonline-mode=false\n", "world/level.dat", "an island",
                        "options.txt", "fov:90"));

        ServerId server = create();
        ground.getOnline(server);

        assertThat(server(server)).extracting(Server::kind, Server::version, Server::memory)
                .containsExactly(ServerKind.NEOFORGE, "1.17.1", 4096);
        assertThat(ground.programs.build(server)).contains("build-1");
        assertThat(ground.folders.files(server)).extracting(file -> file.path()).contains("config/machines.toml",
                "mods/machines-1.jar", "mods/menu-1.jar", "mods/melody-1.jar", "mods/own.jar", "world/level.dat")
                .noneMatch(path -> path.contains("minimap") || path.contains("shaders") || path.contains("zoom")
                        || path.contains("pretty") || path.contains("ops.json") || path.contains("escaped")
                        || path.contains("options.txt") || path.startsWith(".chunkyard/modpack/"));
        assertThat(file(server, "config/machines.toml")).isEqualTo("speed = 2");
        assertThat(file(server, "server.properties")).contains("difficulty=hard", "allow-flight=true", "white-list=true")
                .doesNotContain("online-mode");
        assertThat(mods.list(ground.alex, server).mods()).extracting(now -> now.mod().name(), now -> now.mod().packed())
                .containsExactly(tuple("My own", true), tuple("The machines", true), tuple("The melody", true),
                        tuple("The menu", true));
        assertThat(now(server)).satisfies(now -> {
            assertThat(now.name()).isEqualTo("Skyforge");
            assertThat(now.number()).isEqualTo("1.1");
            assertThat(now.installed()).isTrue();
            assertThat(now.mods()).isEqualTo(4);
            assertThat(now.leftOut()).containsExactlyInAnyOrder("The minimap", "My zoom");
        });
        assertThat(vault.backups(server)).isEmpty();
        assertThat(ground.properties.isOpen(server)).isFalse();
    }

    @Test
    void sayingWhatItWouldMeanForThisComputer() {
        modpacks.offers(1, "1.17.1", IntStream.range(0, 210).mapToObj(i -> mod("mod" + i, 1)).toList(),
                Map.of());

        assertThat(manage.search(ground.alex, Source.MODRINTH, Topic.MAGIC, "sky", 0)).singleElement()
                .satisfies(found -> {
                    assertThat(found.memory()).hasValue(7 * 1024);
                    assertThat(found.fit()).contains(Fit.FITS);
                });
        ground.newServer("26.4.1");
        ground.newServer("26.4.1");
        ground.newServer("26.4.1");
        ModpackDetails details = manage.look(ground.alex, Source.MODRINTH, PROJECT);
        assertThat(details.mods()).isEqualTo(210);
        assertThat(details.fit()).isEqualTo(Fit.TIGHT);
        assertRefused(ErrorCode.MODPACK_NOT_FOUND, () -> manage.look(ground.alex, Source.MODRINTH, "made up"));
        assertRefused(ErrorCode.MODPACK_NOT_FOUND, () -> manage.look(ground.alex, Source.CURSEFORGE, PROJECT));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> manage.look(ground.robin, Source.MODRINTH, PROJECT));
    }

    @Test
    void aModThatOnlyWorksInTheGameOfAPlayerIsLeftOutOnTheWay() {
        catalog.offers("machines", 1);
        catalog.offers("prism", 1, Friends.ONLY_THEY_USE_IT, List.of(), List.of());
        modpacks.offers(1, "1.17.1", List.of(mod("machines", 1), mod("tooltips", 1), mod("resewn", 1), mod("prism", 1),
                mod("scoreboard", 1), item("mods/hud-1.jar", "hud 1", false)), Map.of());
        ServerId server = create();
        await(() -> ground.state(server) == ServerState.STARTING);

        fail(server, "\tCIT Resewn (resewn) has failed to load correctly",
                "java.lang.NoClassDefFoundError: net/minecraft/client/renderer/texture/atlas/SpriteSource");
        await(() -> ground.state(server) == ServerState.STARTING);
        assertThat(ground.folders.contains(server, "mods/resewn-1.jar")).isFalse();
        assertThat(ground.folders.contains(server, "mods/resewn-1.jar.disabled")).isTrue();
        fail(server, "\tMod ID: 'prism', Requested by: 'tooltips', Expected range: '[1,)', Actual version: '[MISSING]'",
                "\tMod ID: 'hud', Requested by: 'scoreboard', Expected range: '[1,)', Actual version: '[MISSING]'");
        await(() -> ground.state(server) == ServerState.STARTING);
        ground.getOnline(server);

        assertThat(file(server, "mods/prism-1.jar")).isEqualTo("prism 1");
        assertThat(file(server, "mods/tooltips-1.jar")).isEqualTo("tooltips 1");
        assertThat(ground.folders.contains(server, "mods/scoreboard-1.jar")).isFalse();
        assertThat(now(server).leftOut()).containsExactly("My resewn", "My scoreboard");
        assertThat(now(server).mods()).isEqualTo(3);
        ground.restart(server);
        assertThat(ground.folders.contains(server, "mods/resewn-1.jar")).isFalse();
    }

    @Test
    void whatTheMakersLeftOutComesBackIfTheServerAsksForIt() {
        catalog.offers("textures", 1, Friends.ONLY_THEY_USE_IT, List.of(), List.of());
        catalog.offers("speed", 1, Friends.ONLY_THEY_USE_IT, List.of(), List.of());
        catalog.offers("shaders", 1, Friends.ONLY_THEY_USE_IT, List.of(), List.of());
        modpacks.offers(1, "1.17.1", List.of(mod("blocks", 1), mod("swords", 1), item("mods/shaders-1.jar", "shaders 1", false),
                item("mods/textures-1.jar", "textures 1", false), item("mods/speed-1.jar", "speed 1", false)), Map.of());
        ServerId server = create();
        await(() -> ground.state(server) == ServerState.STARTING);
        assertThat(now(server).leftOut()).containsExactly("The shaders", "The textures", "The speed");

        fail(server, "\tMod ID: 'textures', Requested by: 'blocks', Expected range: '[1,)', Actual version: '[MISSING]'",
                "\tMod ID: 'speed', Requested by: 'swords', Expected range: '[1,)', Actual version: '[MISSING]'");
        await(() -> ground.state(server) == ServerState.STARTING);
        assertThat(file(server, "mods/textures-1.jar")).isEqualTo("textures 1");
        assertThat(file(server, "mods/speed-1.jar")).isEqualTo("speed 1");
        fail(server, "\tSpeed (speed) has failed to load correctly",
                "java.lang.NoClassDefFoundError: net/minecraft/client/Minecraft");
        await(() -> ground.state(server) == ServerState.STARTING);
        fail(server, "\tMod ID: 'speed', Requested by: 'swords', Expected range: '[1,)', Actual version: '[MISSING]'");
        await(() -> ground.state(server) == ServerState.STARTING);
        ground.getOnline(server);

        assertThat(ground.folders.files(server)).extracting(file -> file.path()).filteredOn(path -> path.startsWith("mods/"))
                .containsExactlyInAnyOrder("mods/blocks-1.jar", "mods/textures-1.jar", "mods/speed-1.jar.disabled",
                        "mods/swords-1.jar.disabled");
        assertThat(now(server).leftOut()).containsExactly("The shaders", "The speed", "My swords");
    }

    @Test
    void whatNobodyCanHelpWithIsForAPerson() {
        modpacks.offers(1, "1.17.1", List.of(mod("machines", 1)), Map.of());
        ServerId server = create();
        await(() -> ground.state(server) == ServerState.STARTING);

        fail(server, "\tMachines (machines) has failed to load correctly", "java.lang.NullPointerException: null");

        await(() -> ground.state(server) == ServerState.FAILED);
        assertThat(mods.list(ground.alex, server).setback()).get().extracting(Setback::said)
                .isEqualTo(List.of("Machines (machines) has failed to load correctly"));
        assertThat(file(server, "mods/machines-1.jar")).isEqualTo("machines 1");
    }

    @Test
    void withoutItsModpackANewServerDoesNotStart() {
        modpacks.offers(1, "1.17.1", List.of(mod("machines", 1)), Map.of());
        modpacks.downloadsFail = true;
        ServerId server = create();
        await(() -> ground.state(server) == ServerState.FAILED);

        assertThat(ground.fleet.now(server).status().problem()).contains(ErrorCode.DOWNLOAD_FAILED);
        assertThat(now(server).installed()).isFalse();
        modpacks.downloadsFail = false;
        ground.start(server);

        assertThat(file(server, "mods/machines-1.jar")).isEqualTo("machines 1");
        assertThat(now(server).installed()).isTrue();
    }

    @Test
    void someFilesHaveToComeFromAPerson() {
        modpacks.offers(1, "1.17.1", List.of(mod("machines", 1), byHand("mods/voice.jar", "voice 1")), Map.of());
        ServerId server = create();

        assertThat(ground.state(server)).isEqualTo(ServerState.OFF);
        assertThat(now(server).missing()).extracting(Item::file).containsExactly("voice.jar");
        ground.fleet.start(server);
        await(() -> ground.state(server) == ServerState.FAILED);
        assertThat(ground.fleet.now(server).status().problem()).contains(ErrorCode.MODPACK_FILES_MISSING);
        assertRefused(ErrorCode.MODPACK_FILE_WRONG, () -> bring(server, "voice 2"));
        bring(server, "voice 1");

        assertThat(now(server).missing()).isEmpty();
        ground.start(server);
        assertThat(file(server, "mods/voice.jar")).isEqualTo("voice 1");
        assertThat(ground.folders.files(server)).noneMatch(file -> file.path().startsWith(".chunkyard/modpack-files"));
    }

    private void bring(ServerId server, String content) {
        manage.bring(ground.alex, server, "voice (1).jar",
                new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void anUpdateKeepsWhatSomebodyHasChanged() {
        catalog.offers("machines", 1);
        catalog.offers("magic", 1);
        catalog.offers("old", 1);
        modpacks.offers(1, "1.17.1", List.of(mod("machines", 1), mod("magic", 1), mod("old", 1)),
                Map.of("config/machines.toml", "speed = 1", "config/magic.toml", "mana = 1", "config/old.toml", "old",
                        "config/deleted.toml", "nobody wants this"));
        ServerId server = playedServer();
        catalog.offers("furniture", 1);
        mods.add(ground.alex, server, "furniture");
        mods.turn(ground.alex, server, ModId.of("magic-1.jar"), false);
        ground.restart(server);
        ground.folders.write(server, "config/machines.toml", "speed = 7");
        ground.folders.write(server, "config/magic.toml", "mana = 7");
        ground.folders.delete(server, "config/deleted.toml");
        assertRefused(ErrorCode.MOD_PACKED, () -> mods.remove(ground.alex, server, ModId.of("old-1.jar")));

        catalog.offers("machines", 2);
        catalog.offers("magic", 2);
        modpacks.offers(2, "26.4.1", List.of(mod("machines", 2), mod("magic", 2), mod("trains", 1)),
                Map.of("config/machines.toml", "speed = 2", "config/magic.toml", "mana = 1",
                        "config/deleted.toml", "nobody wants this"));
        look(server);
        assertThat(updates.attention()).singleElement()
                .extracting(Attention::kind, Attention::version).containsExactly(Attention.Kind.MODPACK_UPDATE, Optional.of("1.2"));
        assertThat(manage.check(ground.alex, server)).satisfies(check -> {
            assertThat(check.content().minecraft()).isEqualTo("26.4.1");
            assertThat(check.left()).isEmpty();
            assertThat(check.mods()).extracting(fit -> fit.mod().name()).containsExactly("The furniture");
        });
        update(server);
        ground.getOnline(server);

        assertThat(server(server).version()).isEqualTo("26.4.1");
        assertThat(ground.programs.build(server)).contains("build-2");
        assertThat(ground.folders.files(server)).extracting(file -> file.path())
                .filteredOn(path -> path.startsWith("mods/") || path.startsWith("config/"))
                .containsExactlyInAnyOrder("mods/machines-2.jar", "mods/magic-2.jar.disabled", "mods/trains-1.jar",
                        "mods/furniture-1.jar", "config/machines.toml", "config/magic.toml");
        assertThat(file(server, "config/machines.toml")).isEqualTo("speed = 2");
        assertThat(file(server, "config/magic.toml")).isEqualTo("mana = 7");
        assertThat(vault.backups(server)).extracting(Backup::reason)
                .containsExactlyInAnyOrder(Reason.BEFORE_CHANGING_MODS, Reason.BEFORE_MODPACK_UPDATE);
        assertThat(updates.attention()).isEmpty();
        assertThat(now(server).last()).get().extracting(ModpackNow.Done::from, ModpackNow.Done::by)
                .containsExactly("1.1", Optional.of("alex"));

        manage.undo(ground.alex, server);
        await(() -> vault.runner.running().isEmpty());
        ground.getOnline(server);
        assertThat(server(server).version()).isEqualTo("1.17.1");
        assertThat(now(server).number()).isEqualTo("1.1");
        assertThat(file(server, "config/machines.toml")).isEqualTo("speed = 7");
        assertThat(now(server).last()).isEmpty();
    }

    @Test
    void anUpdateThatDoesNotStartGoesBackOnItsOwn() {
        modpacks.offers(1, "1.17.1", List.of(mod("machines", 1)), Map.of());
        ServerId server = playedServer();
        modpacks.offers(2, "26.4.1", List.of(mod("machines", 2)), Map.of());
        update(server);
        assertThat(file(server, "mods/machines-2.jar")).isEqualTo("machines 2");

        fail(server, "\tMachines (machines) has failed to load correctly", "java.lang.NullPointerException: null");
        ground.getOnline(server);

        assertThat(file(server, "mods/machines-1.jar")).isEqualTo("machines 1");
        assertThat(server(server).version()).isEqualTo("1.17.1");
        assertThat(now(server).setback()).contains(new UpgradeSetback("1.2", new Setback(ErrorCode.MODS_KEEP_IT_DOWN, true,
                List.of("Machines (machines) has failed to load correctly"))));
        look(server);
        assertThat(updates.attention()).extracting(Attention::kind).containsExactly(Attention.Kind.MODPACK_SET_BACK);
        assertThat(manage.remind(ground.alex, server, false).reminder()).isFalse();
        assertThat(updates.attention()).isEmpty();
        modpacks.downloadsFail = true;
        manage.update(ground.alex, server);
        ground.getOnline(server);
        assertThat(now(server).setback().orElseThrow().setback().problem()).isEqualTo(ErrorCode.DOWNLOAD_FAILED);
    }

    @Test
    void theSoftwareAndTheGameFollowTheModpack() {
        modpacks.offers(1, "1.17.1", List.of(mod("machines", 1)), Map.of());
        ServerId server = playedServer();
        catalog.offers("furniture", 1);
        mods.add(ground.alex, server, "furniture");
        ground.restart(server);

        assertThat(ground.programs.build(server)).contains("build-1");
        assertThat(ground.programs.newerBuild(server(server))).isEmpty();
        assertThat(shelf.hasModpack(server)).isTrue();
    }

    @Test
    void friendsGetTheModpackAndWhatWasAddedToIt() throws IOException {
        catalog.offers("machines", 1);
        catalog.offers("magic", 1);
        modpacks.offers(1, "1.17.1", List.of(mod("machines", 1), mod("magic", 1)), Map.of());
        ServerId server = playedServer();
        List<Pack> packs = new ArrayList<>();
        OpenPack open = new OpenPack(ground.fleet, shelf, ground.programs, ground.folders, catalogs,
                (pack, _) -> packs.add(pack));
        var key = server(server).joinKey();

        assertThat(open.look(key).orElseThrow()).satisfies(content -> {
            assertThat(content.needed()).isEmpty();
            assertThat(content.modpack().orElseThrow().whole()).isTrue();
            assertThat(content.modpack().orElseThrow().number()).isEqualTo("1.1");
        });
        catalog.offers("furniture", 1);
        mods.add(ground.alex, server, "furniture");
        mods.turn(ground.alex, server, ModId.of("magic-1.jar"), false);
        ground.restart(server);
        assertThat(open.look(key).orElseThrow()).satisfies(content -> {
            assertThat(content.needed()).containsExactly("The furniture");
            assertThat(content.modpack().orElseThrow().whole()).isFalse();
        });
        open.write(key, "play.example.com", OutputStream.nullOutputStream());
        assertThat(packs).singleElement().satisfies(pack -> {
            assertThat(pack.parts()).extracting(part -> part.mod().file()).containsExactly("furniture-1.jar");
            assertThat(pack.modpack().orElseThrow().without()).containsExactly("mods/magic-1.jar");
        });
    }
}
