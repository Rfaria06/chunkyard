package chunkyard.adapter.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerId;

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

    private static InputStream stream(String content) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }
}
