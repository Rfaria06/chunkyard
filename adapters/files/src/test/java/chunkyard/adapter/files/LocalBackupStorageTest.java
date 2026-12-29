package chunkyard.adapter.files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.backup.BackupPlace;

class LocalBackupStorageTest {

    @TempDir
    Path data;

    @Test
    void keepsThingsUnderTheirName() throws IOException {
        var storage = new LocalBackupStorage(data, 0);
        assertThat(storage.list("files/")).isEmpty();

        storage.save("files/ab/abcd", 5, content("hello"));
        storage.save("files/ab/abcd", 6, content("hello!"));
        storage.save("servers/one", 3, content("one"));
        Files.writeString(data.resolve("backups/files/ab/._abcd"), "from macOS");

        assertThat(storage.list("files/")).isEqualTo(Map.of("files/ab/abcd", 6L));
        assertThat(storage.list("servers/one")).isEqualTo(Map.of("servers/one", 3L));
        assertThat(storage.open("files/ab/abcd")).hasContent("hello!");
        storage.delete("files/ab/abcd");
        storage.delete("files/ab/abcd");
        assertThat(storage.list("files/")).isEmpty();
        assertThat(storage.open("files/ab/abcd")).isEmpty();
    }

    @Test
    void nothingShowsUpHalfFinished() throws IOException {
        var storage = new LocalBackupStorage(data, 0);

        assertUnreachable(() -> storage.save("files/ab/abcd", 5, () -> new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("The source broke");
            }
        }));

        assertThat(storage.list("files/")).isEmpty();
        assertThat(data.resolve("backups/unfinished")).isEmptyDirectory();
        Files.writeString(data.resolve("backups/unfinished/left-behind"), "by a crash");
        new LocalBackupStorage(data, 0);
        assertThat(data.resolve("backups/unfinished")).isEmptyDirectory();
    }

    @Test
    void leavesRoomForTheWorlds() {
        var storage = new LocalBackupStorage(data, Long.MAX_VALUE);

        assertThatExceptionOfType(ChunkyardException.class)
                .isThrownBy(() -> storage.save("files/ab/abcd", 5, content("hello")))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.DISK_FULL);
    }

    @Test
    void knowsThatItIsOnTheSameDisk() {
        assertThat(new LocalBackupStorage(data, 0).place()).isEqualTo(new BackupPlace(data + "/backups", true));
    }

    @Test
    void saysSoWhenItsFolderCannotBeUsed() throws IOException {
        Files.writeString(data.resolve("backups"), "a file in the way");
        var storage = new LocalBackupStorage(data, 0);

        assertUnreachable(() -> storage.list("files/"));
        assertUnreachable(() -> storage.save("files/ab/abcd", 5, content("hello")));
        assertUnreachable(storage::place);
    }

    private static Supplier<InputStream> content(String text) {
        return () -> new ByteArrayInputStream(text.getBytes());
    }

    private static void assertUnreachable(Runnable request) {
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(request::run)
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.BACKUPS_UNREACHABLE);
    }
}
