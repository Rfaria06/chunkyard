package chunkyard.adapter.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerFolders.Replacement;
import chunkyard.core.server.port.ServerFolders.ServerFile;

class LocalServerFoldersTest {

    private static final String SHA1_OF_HELLO = "aaf4c61ddcc5e8a2dabede0f3b482cd9aea9434d";

    @TempDir
    Path data;

    private final ServerId server = new ServerId(UUID.randomUUID());
    private LocalServerFolders folders;

    @BeforeEach
    void open() {
        folders = new LocalServerFolders(data);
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
    void onlyKeepsACompleteDownload() {
        assertThatExceptionOfType(ChunkyardException.class)
                .isThrownBy(() -> folders.save(server, "server.jar", stream("hell"), SHA1_OF_HELLO))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.DOWNLOAD_FAILED);
        assertThat(folders.contains(server, "server.jar")).isFalse();

        folders.save(server, "server.jar", stream("hello"), SHA1_OF_HELLO);

        assertThat(folders.read(server, "server.jar")).contains("hello");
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
        assertThat(folders.open(server, "world/gone")).isEmpty();
        assertThat(folders.files(new ServerId(UUID.randomUUID()))).isEmpty();
    }

    @Test
    void replacesFilesOnlyOnceAllOfThemAreThere() throws IOException {
        Path folder = data.resolve("servers").resolve(server.toString());
        folders.write(server, "world/level.dat", "new");
        folders.write(server, "world/region/deep/r.9.9.mca", "new land");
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
