package chunkyard.core.arrival;

import static chunkyard.core.Playground.assertRefused;
import static chunkyard.core.Playground.await;
import static chunkyard.core.world.LevelFiles.level;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.server.NewServer;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.StartChanges;
import chunkyard.core.world.WorldShelf;

class ImportTest {

    private final Playground ground = new Playground(ground -> new Unpacking(ground.folders,
            new WorldShelf(ground.folders, ground.properties), StartChanges.NONE));
    private final ImportServer imports = new ImportServer(ground.fleet, ground.create, ground.runtime, ground.folders,
            () -> ground.runtime.now);
    private final WorldShelf worlds = new WorldShelf(ground.folders, ground.properties);
    /** By path. */
    private final Map<String, byte[]> zip = new TreeMap<>();

    @AfterEach
    void close() {
        ground.close();
    }

    @Test
    void aServerFromAnotherManagerGoesOnHere() {
        put("my server/server.properties", "motd=\\u00a7aWinter \\u00a7lbreak\nserver-port=25599\nserver-ip=10.0.0.5\n"
                + "level-name=snow\nwhite-list=false\n");
        put("my server/snow/level.dat", read(level("Snow", "1.17.1", 2000)));
        put("my server/snow/region/r.0.0.mca", "a castle");
        put("my server/snow/session.lock", "");
        put("my server/old/level.dat", read(level("Old", "1.12.2", 1000)));
        put("my server/server.jar", "whatever somebody put there");
        put("my server/libraries/com/example/library.jar", "a library");
        put("my server/logs/latest.log", "what happened");
        put("my server/eula.txt", "eula=true");
        put("my server/whitelist.json", "everybody");
        put("__MACOSX/my server/._server.properties", "junk");

        FoundServer found = look("backup.zip");

        assertThat(found.name()).isEqualTo("Winter break");
        assertThat(found.onlyWorld()).isFalse();
        assertThat(found.kind()).isEqualTo(ServerKind.VANILLA);
        assertThat(found.played()).contains("1.17.1");
        assertThat(found.versions().get(ServerKind.VANILLA)).containsExactly("26.4.1", "1.17.1");
        assertThat(found.worlds()).isEqualTo(2);

        ServerId server = create(found, "1.17.1").server().id();
        ground.getOnline(server);

        assertThat(server).isEqualTo(found.id());
        assertThat(paths(server)).contains("snow/level.dat", "snow/region/r.0.0.mca", "old/level.dat", "whitelist.json",
                        "server.jar")
                .noneMatch(path -> path.startsWith("libraries/") || path.startsWith("logs/") || path.startsWith(".chunkyard/")
                        || path.contains("MACOSX") || path.endsWith("session.lock"));
        assertThat(ground.folders.read(server, "server.jar")).get().isNotEqualTo("whatever somebody put there");
        assertThat(ground.properties.get(server, "server-port")).contains("25565");
        assertThat(ground.properties.get(server, "server-ip")).contains("");
        assertThat(ground.properties.isOpen(server)).isTrue();
        assertThat(worlds.inUse(server)).isEqualTo("snow");
        assertThat(ground.activities.whats()).containsExactly(What.SERVER_IMPORTED);
    }

    @Test
    void onlyAWorldIsEnough() {
        put("Our island/level.dat", read(level("Our island", "1.12.2", 1000)));
        put("Our island/region/r.0.0.mca", "a castle");
        put("Our island/DIM-1/region/r.0.0.mca", "a fortress");

        FoundServer found = look("Our_island.zip");

        assertThat(found.onlyWorld()).isTrue();
        assertThat(found.name()).isEqualTo("Our island");
        assertThat(found.lacksMods()).isFalse();
        ServerId server = create(found, "1.12.2").server().id();
        ground.getOnline(server);
        assertThat(paths(server)).contains("world/region/r.0.0.mca", "world/DIM-1/region/r.0.0.mca");
        assertThat(worlds.nameOf(server, "world")).contains("Our island");
        assertThat(ground.properties.isOpen(server)).isFalse();
    }

    @Test
    void theKindOfServerFollowsFromItsFiles() {
        assertThat(kindOf("bukkit.yml", "plugins/Homes.jar", "plugins/Homes/config.yml")).isEqualTo(ServerKind.PAPER);
        assertThat(kindOf("fabric-server-launch.jar", "mods/lithium.jar")).isEqualTo(ServerKind.FABRIC);
        assertThat(kindOf("libraries/net/neoforged/neoforge/21.1.77/neoforge-21.1.77-server.jar",
                "libraries/net/minecraftforge/srgutils/1.0/srgutils.jar", "mods/create.jar")).isEqualTo(ServerKind.NEOFORGE);
        assertThat(kindOf("forge-1.12.2-14.23.5.2860.jar", "minecraft_server.1.12.2.jar")).isEqualTo(ServerKind.FORGE);
        assertThat(kindOf("minecraft_server.1.12.2.jar")).isEqualTo(ServerKind.VANILLA);
        assertThat(look("a.zip").played()).contains("1.12.2");
    }

    @Test
    void aWorldWithModsSaysThatTheyAreMissing() {
        put("level.dat", read(level("Machines", "1.17.1", 1000, "fabric")));

        FoundServer found = look("machines.zip");

        assertThat(found.kind()).isEqualTo(ServerKind.FABRIC);
        assertThat(found.lacksMods()).isTrue();
        ServerId server = imports.create(ground.alex, found.id(),
                new NewServer("Machines", ServerKind.FABRIC, Optional.of("1.17.1"), OptionalInt.empty(), false, true))
                .server().id();
        assertThat(ground.state(server)).isEqualTo(ServerState.OFF);
        ground.start(server);
        assertThat(paths(server)).contains("world/level.dat");
    }

    /** Many servers keep their worlds somewhere else, and the Nether next to them. */
    @Test
    void worldsMoveToWhereChunkyardLooksForThem() {
        put("server.properties", "level-name=worlds/main");
        put("worlds/main/level.dat", read(level("main", "26.4.1", 1000)));
        put("worlds/main_nether/level.dat", read(level("main", "26.4.1", 1000)));
        put("worlds/main_nether/DIM-1/region/r.0.0.mca", "a fortress");

        ServerId server = create(look("a.zip"), "26.4.1").server().id();
        ground.getOnline(server);

        assertThat(paths(server)).contains("main/level.dat", "main_nether/DIM-1/region/r.0.0.mca");
        assertThat(worlds.names(server)).containsExactly("main");
        assertThat(worlds.inUse(server)).isEqualTo("main");
    }

    /** What Chunkyard gives out as a zip fits exactly, so nothing has to be found out about it. */
    @Test
    void aServerFromChunkyardKeepsItsPrograms() {
        ServerId first = ground.newServer(ServerKind.FABRIC, "1.17.1");
        ground.getOnline(first);
        ground.stop(first);
        ground.folders.files(first).forEach(file -> put(file.path(), ground.folders.read(first, file.path()).orElseThrow()));

        FoundServer found = look("One.zip");

        assertThat(found.kind()).isEqualTo(ServerKind.FABRIC);
        assertThat(found.played()).contains("1.17.1");
        ServerId second = create(found, "1.17.1").server().id();
        ground.getOnline(second);
        assertThat(paths(second)).containsAll(paths(first));
    }

    @Test
    void whatIsNoServerIsRefusedAndLeavesNothingBehind() {
        put("beach.jpg", "sun");
        assertRefused(ErrorCode.IMPORT_EMPTY, () -> look("holiday.zip"));
        assertRefused(ErrorCode.UPLOAD_BROKEN, () -> imports.look(ground.alex, "a.zip", new ByteArrayInputStream(new byte[9])));
        assertThat(ground.folders.all()).isEmpty();

        put("level.dat", read(level("One", "1.17.1", 1)));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> imports.look(ground.robin, "a.zip", zipped()));
        FoundServer found = look("a.zip");
        assertRefused(ErrorCode.ADMIN_ONLY, () -> imports.create(ground.robin, found.id(), wish("1.17.1")));
        assertRefused(ErrorCode.VERSION_UNKNOWN, () -> imports.create(ground.alex, found.id(), wish("1.8.9")));
        imports.discard(ground.alex, found.id());
        assertThat(ground.folders.all()).isEmpty();
        assertRefused(ErrorCode.IMPORT_NOT_FOUND, () -> imports.create(ground.alex, found.id(), wish("1.17.1")));
    }

    @Test
    void whatNobodyWantedIsClearedAwayAndNothingElse() {
        put("level.dat", read(level("One", "1.17.1", 1)));
        ServerId forgotten = look("a.zip").id();
        ServerId stranger = new ServerId(UUID.randomUUID());
        ground.folders.write(stranger, "world/level.dat", "all that is left of a server");
        ground.runtime.now = ground.runtime.now.plus(Duration.ofDays(2));

        ServerId next = look("b.zip").id();

        assertThat(ground.folders.all()).containsExactlyInAnyOrder(next, stranger).doesNotContain(forgotten);
    }

    @Test
    void aBrokenFileIsTriedAgainAndNotForgotten() {
        put("level.dat", read(level("One", "1.17.1", 1)));
        FoundServer found = look("a.zip");
        ground.folders.breaksWhileFinishing = true;

        ServerId server = create(found, "1.17.1").server().id();
        await(() -> ground.state(server) == ServerState.FAILED);
        ground.folders.breaksWhileFinishing = false;
        ground.start(server);

        assertThat(paths(server)).contains("world/level.dat");
    }

    private ServerKind kindOf(String... paths) {
        zip.clear();
        put("server.properties", "");
        for (String path : paths) {
            put(path, "content");
        }
        FoundServer found = look("a.zip");
        return found.kind();
    }

    private FoundServer look(String name) {
        return imports.look(ground.alex, name, zipped());
    }

    private ServerNow create(FoundServer found, String version) {
        return imports.create(ground.alex, found.id(),
                new NewServer(found.name(), found.kind(), Optional.of(version), OptionalInt.empty(), true, true));
    }

    private static NewServer wish(String version) {
        return new NewServer("One", ServerKind.VANILLA, Optional.of(version), OptionalInt.empty(), true, true);
    }

    private List<String> paths(ServerId server) {
        return ground.folders.files(server).stream().map(file -> file.path()).toList();
    }

    private void put(String path, String content) {
        put(path, content.getBytes(StandardCharsets.UTF_8));
    }

    private void put(String path, byte[] content) {
        zip.put(path, content);
    }

    private InputStream zipped() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> file : zip.entrySet()) {
                out.putNextEntry(new ZipEntry(file.getKey()));
                out.write(file.getValue());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }

    private static byte[] read(InputStream in) {
        try {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
