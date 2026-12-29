package chunkyard.adapter.s3;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.backup.BackupPlace;

/** Talks to a real RustFS in the Docker of this computer. */
class BucketStorageTest {

    private static final String KEY = "only-for-tests";

    private static final GenericContainer<?> RUSTFS = new GenericContainer<>("rustfs/rustfs:1.1.0")
            .withEnv("RUSTFS_ACCESS_KEY", KEY)
            .withEnv("RUSTFS_SECRET_KEY", KEY)
            .withExposedPorts(9000)
            .waitingFor(Wait.forHttp("/health").forPort(9000));

    private final String bucket = "test-" + UUID.randomUUID();
    private final BucketStorage storage = storage(KEY);

    @BeforeAll
    static void start() {
        RUSTFS.start();
    }

    @AfterAll
    static void stop() {
        RUSTFS.stop();
    }

    @Test
    void keepsThingsUnderTheirName() throws IOException {
        assertThat(storage.list("files/")).isEmpty();

        storage.save("files/ab/abcd", 5, content("hello"));
        storage.save("files/ab/abcd", 6, content("hello!"));
        storage.save("servers/one", 3, content("one"));
        storage.save("damaged/abcd", 0, InputStream::nullInputStream);

        assertThat(storage.list("files/")).isEqualTo(Map.of("files/ab/abcd", 6L));
        assertThat(storage.list("servers/one")).isEqualTo(Map.of("servers/one", 3L));
        assertThat(storage.list("damaged/")).isEqualTo(Map.of("damaged/abcd", 0L));
        try (InputStream stored = storage.open("files/ab/abcd")) {
            assertThat(stored).hasContent("hello!");
        }
        storage.delete("files/ab/abcd");
        storage.delete("files/ab/abcd");
        assertThat(storage.list("files/")).isEmpty();
        assertThat(storage.open("files/ab/abcd")).isEmpty();
    }

    @Test
    void listsMoreThanOnePage() {
        storage.list("");
        IntStream.range(0, 1100).parallel().forEach(i -> storage.save("files/" + i, 1, content("x")));

        assertThat(storage.list("files/")).hasSize(1100);
    }

    @Test
    void nothingShowsUpHalfFinished() {
        storage.list("");

        assertUnreachable(() -> storage.save("files/ab/abcd", 5, () -> new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("The source broke");
            }
        }));

        assertThat(storage.list("files/")).isEmpty();
    }

    @Test
    void readingOnlyTheBeginningIsFine() throws IOException {
        storage.list("");
        storage.save("files/large", 20 << 20, () -> new ByteArrayInputStream(new byte[20 << 20]));

        for (int i = 0; i < 100; i++) {
            try (InputStream stored = storage.open("files/large")) {
                assertThat(stored.read()).isZero();
            }
        }
    }

    @Test
    void saysSoWhenTheKeyIsWrong() {
        assertUnreachable(() -> storage("wrong").list("files/"));
        assertThat(storage.place()).isEqualTo(new BackupPlace(RUSTFS.getHost() + "/" + bucket, false));
    }

    private BucketStorage storage(String secretKey) {
        S3Settings settings = new S3Settings();
        settings.endpoint = Optional.of(URI.create("http://" + RUSTFS.getHost() + ":" + RUSTFS.getMappedPort(9000)));
        settings.region = "us-east-1";
        settings.bucket = bucket;
        settings.accessKey = Optional.of(KEY);
        settings.secretKey = Optional.of(secretKey);
        return new BucketStorage(settings);
    }

    private static Supplier<InputStream> content(String text) {
        return () -> new ByteArrayInputStream(text.getBytes());
    }

    private static void assertUnreachable(Runnable request) {
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(request::run)
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.BACKUPS_UNREACHABLE);
    }
}
