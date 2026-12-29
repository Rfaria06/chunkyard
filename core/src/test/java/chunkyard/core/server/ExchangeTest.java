package chunkyard.core.server;

import static chunkyard.core.Playground.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import chunkyard.core.ErrorCode;

class ExchangeTest {

    private static final InstantSource CLOCK = InstantSource.fixed(Instant.parse("2026-12-29T12:00:00.123456Z"));

    private final InMemoryFolders folders = new InMemoryFolders();
    private final ServerId server = new ServerId(UUID.randomUUID());

    private static InputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    /** All three are of "hello". */
    @ParameterizedTest
    @ValueSource(strings = {"aaf4c61ddcc5e8a2dabede0f3b482cd9aea9434d",
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            "9b71d224bd62f3785d96d46ad3ea3d73319bfbc2890caadae2dff72519673ca72323c3d99ba5c11d7c7acc6e14b8c5da0c4663475c2e5c3a"
                    + "def46f73bcdec043"})
    void changesNothingIfOneFileIsNotWhatWasPromised(String checksum) {
        folders.write(server, "old.jar", "old");
        Exchange broken = new Exchange();
        broken.put("good.jar", checksum, 5, () -> stream("hello"));
        broken.put("bad.jar", checksum, 5, () -> stream("hell"));
        broken.remove("old.jar");

        assertRefused(ErrorCode.DOWNLOAD_FAILED, () -> broken.carryOut(folders, server, CLOCK, _ -> {
        }));
        assertThat(folders.read(server, "old.jar")).contains("old");
        assertThat(folders.contains(server, "good.jar")).isFalse();

        List<Integer> progress = new ArrayList<>();
        Exchange exchange = new Exchange();
        exchange.put("old.jar", checksum, 5, () -> stream("hello"));
        exchange.remove("old.jar");
        exchange.carryOut(folders, server, CLOCK, progress::add);
        assertThat(folders.read(server, "old.jar")).contains("hello");
        assertThat(progress).endsWith(100);
    }

    @Test
    void saysSoIfOnlySomeFilesAreInPlace() {
        folders.breaksWhileFinishing = true;

        assertRefused(ErrorCode.STOPPED_HALFWAY, () -> new Exchange().carryOut(folders, server, CLOCK, _ -> {
        }));
    }
}
