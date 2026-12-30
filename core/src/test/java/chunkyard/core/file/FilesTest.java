package chunkyard.core.file;

import static chunkyard.core.Playground.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.file.Entry.Kind;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.world.WorldShelf;

class FilesTest {

    private final Playground ground = new Playground();
    private final ManageFiles files = new ManageFiles(ground.fleet, ground.folders, ground.properties,
            new WorldShelf(ground.folders, ground.properties),
            (_, text, _) -> text.contains("mistake") ? Optional.of(new Mistake(3, "a mistake")) : Optional.empty(),
            ground.diary, () -> ground.runtime.now);
    private ServerId server;

    @BeforeEach
    void create() {
        server = ground.newServer(ServerKind.FABRIC, "26.4.1");
        ground.getOnline(server);
        for (String path : new String[] {"config/maps.toml", "config/voice/voice.json", "mods/maps.jar", "ops.json",
                "world/level.dat", "world/data/raids.txt", "world/datapacks/extra/pack.mcmeta", "logs/latest.log",
                ".chunkyard/secret", "chunkyard-mods.properties", "notes.txt"}) {
            ground.folders.write(server, path, "a = 1");
        }
    }

    @AfterEach
    void close() {
        ground.close();
    }

    private TextFile open(String path) {
        return files.open(ground.alex, server, path);
    }

    private Optional<Mistake> save(String path, String text, boolean anyway) {
        return files.save(ground.alex, server, path, text, open(path).state(), anyway);
    }

    @Test
    void showsWhatPeopleCanDoSomethingWith() {
        assertThat(files.list(ground.alex, server, "")).extracting(Entry::path, Entry::kind, Entry::files).containsExactly(
                tuple("config", Kind.FOLDER, 2), tuple("logs", Kind.FOLDER, 1), tuple("mods", Kind.FOLDER, 1),
                tuple("notes.txt", Kind.TEXT, 0), tuple("ops.json", Kind.READ_ONLY, 0),
                tuple("server.properties", Kind.TEXT, 0), tuple("world", Kind.FOLDER, 3));
        assertThat(files.list(ground.alex, server, "world")).extracting(Entry::path, Entry::kind).containsExactly(
                tuple("world/data", Kind.FOLDER), tuple("world/datapacks", Kind.FOLDER), tuple("world/level.dat", Kind.OTHER));
        assertThat(files.list(ground.alex, server, "mods")).extracting(Entry::kind).containsExactly(Kind.OTHER);
    }

    @Test
    void aChangeKeepsWhatWasThereBefore() {
        assertThat(save("config/maps.toml", "a = 2", false)).isEmpty();
        ground.runtime.now = ground.runtime.now.plusSeconds(60);
        assertThat(save("config/maps.toml", "a = mistake", false)).contains(new Mistake(3, "a mistake"));
        assertThat(open("config/maps.toml").text()).isEqualTo("a = 2");
        assertThat(save("config/maps.toml", "a = mistake", true)).isEmpty();

        TextFile file = open("config/maps.toml");
        assertThat(file.text()).isEqualTo("a = mistake");
        assertThat(file.earlier()).hasSize(2);
        assertThat(files.earlier(ground.alex, server, "config/maps.toml", file.earlier().getFirst())).isEqualTo("a = 2");
        assertThat(files.earlier(ground.alex, server, "config/maps.toml", file.earlier().getLast())).isEqualTo("a = 1");
        for (int i = 0; i < 12; i++) {
            ground.runtime.now = ground.runtime.now.plusSeconds(60);
            save("config/maps.toml", "a = " + i, false);
        }
        assertThat(open("config/maps.toml").earlier()).hasSize(10);
    }

    @Test
    void nobodyOverwritesTheChangeOfSomebodyElse() {
        String state = open("notes.txt").state();
        save("notes.txt", "from alex", false);

        assertRefused(ErrorCode.FILE_CHANGED,
                () -> files.save(ground.alex, server, "notes.txt", "from somebody else", state, false));
    }

    @Test
    void changesToTheMainSettingsWaitLikeAnyOther() {
        assertThat(open("server.properties").text()).contains("motd=One").doesNotContain("management-server");

        save("server.properties", open("server.properties").text().replace("motd=One", "motd=Come in") + "pvp=false\n", false);

        assertThat(ground.folders.read(server, "server.properties").orElseThrow()).contains("motd=One");
        assertThat(ground.properties.isWaiting(server, "motd")).isTrue();
        assertThat(ground.properties.isWaiting(server, "white-list")).isFalse();
        assertThat(open("server.properties").text()).contains("motd=Come in", "pvp=false");
        ground.restart(server);
        assertThat(ground.folders.read(server, "server.properties").orElseThrow())
                .contains("motd=Come in", "pvp=false", "management-server-secret");
    }

    @Test
    void whatTheServerNeedsAsItIsStaysThatWay() {
        for (String path : new String[] {"ops.json", "world/data/raids.txt", "logs/latest.log"}) {
            assertThat(open(path).readOnly()).as(path).isTrue();
            assertRefused(ErrorCode.FILE_NOT_EDITABLE,
                    () -> files.save(ground.alex, server, path, "", open(path).state(), true));
            assertRefused(ErrorCode.FILE_NOT_EDITABLE, () -> files.delete(ground.alex, server, path));
        }
        assertRefused(ErrorCode.FILE_NOT_FOUND, () -> open(".chunkyard/secret"));
        assertRefused(ErrorCode.FILE_NOT_FOUND, () -> open("chunkyard-mods.properties"));
        for (String path : new String[] {"../other/notes.txt", "/etc/passwd", "config//maps.toml", "config/./x", ""}) {
            assertRefused(ErrorCode.FILE_PATH_INVALID, () -> open(path));
        }
        assertRefused(ErrorCode.FILE_NOT_EDITABLE,
                () -> files.upload(ground.alex, server, "mods", "other.jar", content("a")));
        assertRefused(ErrorCode.FILE_NOT_EDITABLE,
                () -> files.upload(ground.alex, server, "", "server.jar", content("a")));
        assertRefused(ErrorCode.FILE_PATH_INVALID,
                () -> files.upload(ground.alex, server, "config", "../../x", content("a")));
    }

    @Test
    void filesComeAndGo() throws IOException {
        files.upload(ground.alex, server, "world/datapacks", "more.zip", content("a pack"));
        assertThat(files.list(ground.alex, server, "world/datapacks")).extracting(Entry::path)
                .contains("world/datapacks/more.zip");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        files.download(ground.alex, server, "world/datapacks/more.zip", out);
        assertThat(out.toString(StandardCharsets.UTF_8)).isEqualTo("a pack");

        files.delete(ground.alex, server, "notes.txt");
        assertRefused(ErrorCode.FILE_NOT_FOUND, () -> open("notes.txt"));
        assertRefused(ErrorCode.FILE_NOT_FOUND, () -> files.delete(ground.alex, server, "notes.txt"));
        assertThat(files.earlier(ground.alex, server, "notes.txt", ground.runtime.now)).isEqualTo("a = 1");
    }

    @Test
    void ofALongLogTheEndIsShown() throws IOException {
        ByteArrayOutputStream zipped = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(zipped)) {
            gzip.write("start\n".getBytes(StandardCharsets.UTF_8));
            gzip.write("x".repeat(1_300_000).getBytes(StandardCharsets.UTF_8));
            gzip.write("\nthe end".getBytes(StandardCharsets.UTF_8));
        }
        ground.folders.save(server, "logs/2026-12-28-1.log.gz", new ByteArrayInputStream(zipped.toByteArray()));

        TextFile log = open("logs/2026-12-28-1.log.gz");

        assertThat(log.cut()).isTrue();
        assertThat(log.text()).hasSize(512 * 1024).endsWith("the end").doesNotContain("start");
    }

    @Test
    void whatIsNoTextCannotBeOpened() {
        ground.folders.save(server, "config/data.bin", new ByteArrayInputStream(new byte[] {1, 0, (byte) 0xff}));

        assertRefused(ErrorCode.FILE_NOT_EDITABLE, () -> open("config/data.bin"));
    }

    @Test
    void onlyAdminsGetToTheFiles() {
        assertRefused(ErrorCode.ADMIN_ONLY, () -> files.list(ground.robin, server, ""));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> files.open(ground.robin, server, "notes.txt"));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> files.save(ground.robin, server, "notes.txt", "", "", true));
        assertRefused(ErrorCode.ADMIN_ONLY,
                () -> files.earlier(ground.robin, server, "notes.txt", ground.runtime.now));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> files.upload(ground.robin, server, "", "a.txt", content("a")));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> files.delete(ground.robin, server, "notes.txt"));
        assertRefused(ErrorCode.ADMIN_ONLY,
                () -> files.download(ground.robin, server, "notes.txt", new ByteArrayOutputStream()));
    }

    private static InputStream content(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
