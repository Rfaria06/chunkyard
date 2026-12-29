package chunkyard.core.world;

import static chunkyard.core.Playground.assertRefused;
import static chunkyard.core.Playground.await;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.backup.Backup;
import chunkyard.core.backup.BackupTestVault;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerState;

class WorldsTest {

    private final Playground ground = new Playground();
    private final WorldShelf shelf = new WorldShelf(ground.folders, ground.properties);
    private final BackupTestVault vault = new BackupTestVault(ground, shelf, ZoneOffset.UTC);
    private final ManageWorlds worlds = new ManageWorlds(ground.fleet, shelf, vault.runner);

    @AfterEach
    void close() {
        ground.close();
    }

    @Test
    void aServerStartsWithOneWorldThatHasItsPicture() {
        ServerId server = ground.stoppedServer("26.4.1");

        assertThat(worlds.list(ground.alex, server)).singleElement().satisfies(world -> {
            assertThat(world.name()).isEmpty();
            assertThat(world.inUse()).isTrue();
            assertThat(world.picture()).isEqualTo(ground.fleet.now(server).server().picture());
        });
    }

    @Test
    void startingOverKeepsTheOldWorldAndTheGameRules() {
        ServerId server = ground.onlineServer("26.4.1");
        ground.folders.write(server, "world/level.dat", "the castle");
        shelf.note(server, "world", Map.of(WorldShelf.RULE + "KEEP_INVENTORY", "true"), Set.of());
        World first = worlds.list(ground.alex, server).getFirst();

        World fresh = worlds.create(ground.alex, server, "The nörth!", Optional.of(" 404 "));
        assertThat(fresh.inUse()).isFalse();
        assertThat(fresh.picture()).isNotEqualTo(first.picture());
        assertThat(ground.state(server)).isEqualTo(ServerState.ONLINE);

        worlds.use(ground.alex, server, fresh.id());
        ground.getOnline(server);
        assertThat(ground.folders.read(server, "server.properties").orElseThrow())
                .contains("level-name=world-the-north", "level-seed=404");
        assertThat(worlds.list(ground.alex, server)).extracting(world -> world.name().orElse("first"), World::inUse)
                .containsExactly(tuple("The nörth!", true),
                        tuple("first", false));
        assertThat(ground.folders.read(server, "world/level.dat")).contains("the castle");
        assertThat(shelf.note(server, "world-the-north", WorldShelf.WAITING_RULE + "KEEP_INVENTORY")).contains("true");

        ground.stop(server);
        worlds.use(ground.alex, server, first.id());
        assertThat(ground.state(server)).isEqualTo(ServerState.OFF);
        assertThat(worlds.list(ground.alex, server).getFirst().id()).isEqualTo(first.id());
        assertThat(ground.properties.get(server, "level-seed")).contains("");
    }

    @Test
    void anUploadedWorldKeepsItsNameAndSaysWhenItWasPlayed() {
        ServerId server = ground.stoppedServer("1.17.1");

        World uploaded = worlds.upload(ground.alex, server, Optional.empty(), level("Our island", "1.12.2", 1000));

        assertThat(uploaded.name()).contains("Our island");
        assertThat(uploaded.lastPlayed()).contains(Instant.ofEpochMilli(1000));
        assertThat(worlds.upload(ground.alex, server, Optional.of("Mine"), level("Our island", "1.17.1", 1)).name())
                .contains("Mine");
        assertThat(worlds.rename(ground.alex, server, uploaded.id(), "Yours").name()).contains("Yours");
    }

    @Test
    void aWorldFromANewerMinecraftIsRefused() {
        ServerId server = ground.stoppedServer("1.17.1");

        assertRefused(ErrorCode.WORLD_TOO_NEW,
                () -> worlds.upload(ground.alex, server, Optional.empty(), level("Future", "26.4.1", 1)));
        assertThat(worlds.list(ground.alex, server)).hasSize(1);

        // The server can also have gone back to an older version since the world was played.
        ground.folders.save(server, "world-future/level.dat", level("Future", "26.4.1", 1));
        assertRefused(ErrorCode.WORLD_TOO_NEW, () -> worlds.use(ground.alex, server, WorldId.of("world-future")));
    }

    @Test
    void aDeletedWorldIsStillInTheBackupMadeRightBefore() {
        ServerId server = ground.stoppedServer("26.4.1");
        World first = worlds.list(ground.alex, server).getFirst();
        World other = worlds.create(ground.alex, server, "First try", Optional.empty());
        ground.folders.write(server, "world-first-try/level.dat", "a hut");

        assertRefused(ErrorCode.WORLD_IN_USE, () -> worlds.delete(ground.alex, server, first.id()));
        worlds.delete(ground.alex, server, other.id());

        await(() -> worlds.list(ground.alex, server).size() == 1);
        await(() -> vault.runner.running().isEmpty());
        List<Backup> backups = vault.backups(server);
        assertThat(backups).singleElement().extracting(Backup::reason).isEqualTo(Backup.Reason.BEFORE_DELETING_WORLD);
        vault.goBack(server, backups.getFirst());
        await(() -> worlds.list(ground.alex, server).size() == 2);
        assertThat(ground.folders.read(server, "world-first-try/level.dat")).contains("a hut");
    }

    @Test
    void theOtherDimensionsOfAnOlderPaperServerAreNoWorldsOfTheirOwn() {
        ServerId server = ground.stoppedServer("1.17.1");
        World other = worlds.create(ground.alex, server, "Two", Optional.empty());
        for (String folder : List.of("world", "world_nether", "world_the_end", "world-two", "world-two_nether", "cave_nether")) {
            ground.folders.write(server, folder + "/level.dat", "1234567890");
        }

        assertThat(worlds.list(ground.alex, server)).extracting(world -> world.name().orElse("first"))
                .containsExactlyInAnyOrder("first", "Two", "cave_nether");
        assertThat(worlds.list(ground.alex, server).getFirst().size()).isEqualTo(30);
        worlds.delete(ground.alex, server, other.id());
        await(() -> !ground.folders.contains(server, "world-two_nether"));
        assertThat(ground.folders.contains(server, "world_nether")).isTrue();
    }

    @Test
    void whatCannotWorkIsRefused() {
        ServerId server = ground.stoppedServer("26.4.1");
        WorldId first = worlds.list(ground.alex, server).getFirst().id();

        assertRefused(ErrorCode.WORLD_NAME_INVALID, () -> worlds.create(ground.alex, server, " ", Optional.empty()));
        assertRefused(ErrorCode.WORLD_NOT_FOUND, () -> worlds.use(ground.alex, server, WorldId.of("made-up")));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> worlds.list(ground.robin, server));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> worlds.create(ground.robin, server, "One", Optional.empty()));
        assertRefused(ErrorCode.ADMIN_ONLY,
                () -> worlds.upload(ground.robin, server, Optional.empty(), InputStream.nullInputStream()));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> worlds.rename(ground.robin, server, first, "One"));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> worlds.use(ground.robin, server, first));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> worlds.delete(ground.robin, server, first));
    }

    /** A level.dat with a few of the many things that are in a real one. */
    private static InputStream level(String name, String version, long lastPlayed) {
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(file))) {
            tag(out, 10, "");
            tag(out, 10, "Data");
            tag(out, 11, "Spawn");
            out.writeInt(2);
            out.writeLong(0);
            tag(out, 9, "ServerBrands");
            out.writeByte(8);
            out.writeInt(1);
            out.writeUTF("vanilla");
            tag(out, 10, "Version");
            tag(out, 1, "Snapshot");
            out.writeByte(0);
            tag(out, 8, "Name");
            out.writeUTF(version);
            out.writeByte(0);
            tag(out, 4, "LastPlayed");
            out.writeLong(lastPlayed);
            tag(out, 8, "LevelName");
            out.writeUTF(name);
            out.writeByte(0);
            out.writeByte(0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new ByteArrayInputStream(file.toByteArray());
    }

    private static void tag(DataOutputStream out, int type, String name) throws IOException {
        out.writeByte(type);
        out.writeUTF(name);
    }
}
