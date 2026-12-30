package chunkyard.adapter.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerFolders.Replacement;
import chunkyard.core.server.port.ServerFolders.ServerFile;
import chunkyard.core.server.port.ServerFolders.Zip;

class LocalServerFoldersTest {

    @TempDir
    Path data;

    private final ServerId server = new ServerId(UUID.randomUUID());
    private LocalServerFolders folders;

    @BeforeEach
    void open() {
        folders = new LocalServerFolders(data);
    }

    @Test
    void findsTheWorldWhereverItIsInAZip() throws IOException {
        folders.unpackWorld(server, "one", zip("level.dat", "region/r.0.0.mca", "session.lock"));
        folders.unpackWorld(server, "two", zip("__MACOSX/My world/level.dat", "My world/._level.dat", "My world/level.dat",
                "My world/DIM-1/region/r.0.0.mca", "My world/datapacks/extra/level.dat", "readme.txt"));
        folders.unpackWorld(server, "three", zip("server.jar", "old_nether\\level.dat", "zebra\\level.dat"));

        assertThat(folders.files(server)).extracting(ServerFile::path).containsExactlyInAnyOrder(
                "one/level.dat", "one/region/r.0.0.mca",
                "two/level.dat", "two/DIM-1/region/r.0.0.mca", "two/datapacks/extra/level.dat", "three/level.dat");
        assertThat(folders.read(server, "two/level.dat")).contains("My world/level.dat");
        assertThat(folders.read(server, "three/level.dat")).contains("zebra\\level.dat");
    }

    @Test
    void anUploadWithoutAWorldLeavesNothingBehind() throws IOException {
        assertUploadRefused(ErrorCode.WORLD_MISSING, zip("server.jar", "world/region/r.0.0.mca"));
        assertUploadRefused(ErrorCode.UPLOAD_BROKEN, new ByteArrayInputStream("no zip".getBytes(StandardCharsets.UTF_8)));
        assertUploadRefused(ErrorCode.UPLOAD_BROKEN, zip("level.dat", "../../../escaped.txt"));

        assertThat(folders.files(server)).isEmpty();
        assertThat(data.resolve("escaped.txt")).doesNotExist();
    }

    @Test
    void looksIntoAZipWithoutUnpackingIt() throws IOException {
        folders.save(server, "a.zip", zip("my server\\server.properties", "my server/world/level.dat"));

        try (Zip zip = folders.openZip(server, "a.zip")) {
            assertThat(zip.files()).extracting(ServerFile::path)
                    .containsExactlyInAnyOrder("my server/server.properties", "my server/world/level.dat");
            assertThat(zip.open("my server/server.properties")).hasContent("my server\\server.properties");
        }
        folders.write(server, "b.zip", "no zip");
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(() -> folders.openZip(server, "b.zip"))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.UPLOAD_BROKEN);
    }

    @Test
    void aServerGoesWithEverythingInItsFolder() throws IOException {
        ServerId other = new ServerId(UUID.randomUUID());
        assertThat(folders.all()).isEmpty();
        folders.write(server, "world/level.dat", "a world");
        folders.write(other, "world/level.dat", "another one");
        Files.createDirectories(data.resolve("servers/lost+found"));
        Files.createSymbolicLink(data.resolve("servers").resolve(server.toString()).resolve("link"),
                data.resolve("servers").resolve(other.toString()));
        assertThat(folders.all()).containsExactlyInAnyOrder(server, other);

        folders.deleteAll(server);
        folders.deleteAll(server);

        assertThat(folders.all()).containsExactly(other);
        assertThat(folders.read(other, "world/level.dat")).contains("another one");
    }

    @Test
    void whatAnInterruptedUploadLeftIsClearedAwayLater() throws IOException {
        folders.write(server, ".chunkyard/upload-old/upload.zip", "half a world");
        folders.write(server, ".chunkyard/upload-new/upload.zip", "still arriving");
        Path uploads = data.resolve("servers").resolve(server.toString()).resolve(".chunkyard");
        Files.setLastModifiedTime(uploads.resolve("upload-old"),
                FileTime.from(Instant.now().minus(Duration.ofDays(2))));

        folders.unpackWorld(server, "one", zip("level.dat"));

        assertThat(uploads.resolve("upload-old")).doesNotExist();
        assertThat(uploads.resolve("upload-new")).exists();
    }

    @Test
    void unpacksEverythingOfAModpack() throws IOException {
        folders.unpack(server, ".chunkyard/modpack", zip("overrides/config/a.toml", "server-overrides/mods/b.jar"));

        assertThat(folders.read(server, ".chunkyard/modpack/overrides/config/a.toml")).contains("overrides/config/a.toml");
        assertThat(folders.read(server, ".chunkyard/modpack/server-overrides/mods/b.jar")).isPresent();
        assertThatExceptionOfType(ChunkyardException.class)
                .isThrownBy(() -> folders.unpack(server, "other", zip("overrides/../../../../escaped.txt")))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.UPLOAD_BROKEN);
    }

    private void assertUploadRefused(ErrorCode code, InputStream zip) {
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(() -> folders.unpackWorld(server, "one", zip))
                .extracting(ChunkyardException::code).isEqualTo(code);
    }

    /** Every file says its own name. */
    private static InputStream zip(String... names) throws IOException {
        ByteArrayOutputStream zipped = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(zipped)) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(name.getBytes(StandardCharsets.UTF_8));
            }
        }
        return new ByteArrayInputStream(zipped.toByteArray());
    }

    @Test
    void deletesAFolderWithEverythingInIt() {
        folders.write(server, "world/region/r.0.0.mca", "land");
        folders.write(server, "chunkyard.properties", "a=b");

        folders.delete(server, "world");
        folders.delete(server, "chunkyard.properties");
        folders.delete(server, "never-there");

        assertThat(folders.files(server)).isEmpty();
        assertThat(folders.contains(server, "world")).isFalse();
    }

    @Test
    void readsWhatItWrote() {
        assertThat(folders.contains(server, "eula.txt")).isFalse();
        assertThat(folders.read(server, "eula.txt")).isEmpty();

        folders.write(server, "eula.txt", "eula=false");
        folders.write(server, "eula.txt", "eula=true");

        assertThat(folders.read(server, "eula.txt")).contains("eula=true");
        assertThat(data.resolve("servers").resolve(server.toString()).resolve("eula.txt")).hasContent("eula=true");
    }

    @Test
    void onlyKeepsACompleteFile() {
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("The connection is gone");
            }
        };
        assertThatExceptionOfType(ChunkyardException.class)
                .isThrownBy(() -> folders.save(server, "maps.jar", new SequenceInputStream(stream("hell"), broken)))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.UPLOAD_BROKEN);
        assertThat(folders.files(server)).isEmpty();

        folders.save(server, "maps.jar", stream("hello"));

        assertThat(folders.read(server, "maps.jar")).contains("hello");
    }

    @Test
    void neverLeavesTheFolderOfAServer() {
        assertThatIllegalArgumentException().isThrownBy(() -> folders.read(server, "../other/server.properties"));
    }

    @Test
    void listsAndOpensFilesButNoLinks() throws IOException {
        folders.write(server, "world/level.dat", "level");
        Path folder = data.resolve("servers").resolve(server.toString());
        Files.writeString(data.resolve("secret"), "of Chunkyard");
        Files.createSymbolicLink(folder.resolve("world/link"), data.resolve("secret"));
        Files.createSymbolicLink(folder.resolve("everything"), data);

        assertThat(folders.files(server)).singleElement()
                .matches(file -> file.path().equals("world/level.dat") && file.size() == 5);
        assertThat(folders.open(server, "world/level.dat").orElseThrow()).hasContent("level");
        assertThat(folders.open(server, "world/link")).isEmpty();
        assertThat(folders.open(server, "everything/secret")).isEmpty();
        assertThat(folders.read(server, "world/link")).isEmpty();
        assertThat(folders.read(server, "everything/secret")).isEmpty();
        assertThat(folders.open(server, "world/gone")).isEmpty();
        assertThat(folders.files(new ServerId(UUID.randomUUID()))).isEmpty();
    }

    @Test
    void knowsHowMuchRoomIsLeftBeforeThereIsAnyServer() {
        assertThat(folders.freeSpace()).isPositive();
    }

    @Test
    void replacesFilesOnlyOnceAllOfThemAreThere() throws IOException {
        Path folder = data.resolve("servers").resolve(server.toString());
        folders.write(server, "world/level.dat", "new");
        folders.write(server, "world/region/deep/r.9.9.mca", "new land");
        // A newer Minecraft makes such folders before it has anything to put into them.
        Files.createDirectories(folder.resolve("world/players/data"));
        Files.createDirectories(folder.resolve("other/empty"));
        Files.createSymbolicLink(folder.resolve("mods"), data);
        ServerFile level = new ServerFile("world/level.dat", 3, Instant.ofEpochMilli(1_000));
        ServerFile mod = new ServerFile("mods/a.jar", 3, Instant.ofEpochMilli(2_000));

        try (Replacement given = folders.replaceFiles(server)) {
            given.add(level, stream("old"));
            assertThatThrownBy(() -> given.add(mod, new BrokenStream())).isInstanceOf(UncheckedIOException.class);
        }
        assertThat(folders.read(server, "world/level.dat")).contains("new");
        assertThat(folder.resolve(".chunkyard")).doesNotExist();

        try (Replacement replacement = folders.replaceFiles(server)) {
            replacement.add(level, stream("old"));
            replacement.add(mod, stream("mod"));
            replacement.finish(List.of("world/region/deep/r.9.9.mca"));
        }
        assertThat(folders.files(server)).containsExactlyInAnyOrder(level, mod);
        assertThat(folder.resolve("world/region")).doesNotExist();
        assertThat(folder.resolve("world/players")).doesNotExist();
        assertThat(folder.resolve("other/empty")).exists();
        assertThat(folder.resolve(".chunkyard")).doesNotExist();
        assertThat(data.resolve("a.jar")).doesNotExist();
    }

    private static final class BrokenStream extends InputStream {
        @Override
        public int read() throws IOException {
            throw new IOException("The connection broke");
        }
    }

    private static InputStream stream(String content) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }
}
