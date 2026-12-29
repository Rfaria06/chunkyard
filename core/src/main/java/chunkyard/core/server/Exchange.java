package chunkyard.core.server;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.InstantSource;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntConsumer;
import java.util.function.LongConsumer;
import java.util.function.Supplier;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerFolders.Replacement;
import chunkyard.core.server.port.ServerFolders.ServerFile;

/** Files that a server gets and loses at the same moment, so that nothing has changed if one of them cannot be had. */
public final class Exchange {

    /** Nobody minds this many, and more are hardly faster. */
    private static final int AT_ONCE = 6;

    private final Map<String, NewFile> files = new LinkedHashMap<>();
    private final Set<String> gone = new HashSet<>();

    /** @param checksum SHA-1, SHA-256 or SHA-512 */
    public void put(String path, String checksum, long size, Supplier<InputStream> source) {
        files.put(path, new NewFile(checksum, size, source));
    }

    public void remove(String path) {
        gone.add(path);
    }

    /**
     * The server must not run.
     *
     * @param progress hears how much was fetched, in percent
     * @throws ChunkyardException with {@code DOWNLOAD_FAILED} or {@code DISK_FULL} if nothing has changed, and with
     *                            {@code STOPPED_HALFWAY} if some files are exchanged and others are not
     */
    public void carryOut(ServerFolders folders, ServerId server, InstantSource clock, IntConsumer progress) {
        long size = Math.max(1, files.values().stream().mapToLong(NewFile::size).sum());
        AtomicLong fetched = new AtomicLong();
        LongConsumer meter = read -> progress.accept((int) Math.min(100, fetched.addAndGet(read) * 100 / size));
        try (Replacement replacement = folders.replaceFiles(server)) {
            fetch(replacement, clock, meter);
            gone.removeAll(files.keySet());
            finish(replacement);
        }
    }

    /** Most of the time goes by while somebody far away looks for the next file, so there are always a few on their way. */
    private void fetch(Replacement replacement, InstantSource clock, LongConsumer meter) {
        try (ExecutorService threads = Executors.newFixedThreadPool(AT_ONCE, Thread.ofVirtual().factory())) {
            List<Future<?>> all = new ArrayList<>();
            files.forEach((path, file) -> all.add(threads.submit(() -> fetch(path, file, replacement, clock, meter))));
            try {
                for (Future<?> one : all) {
                    one.get();
                }
            } catch (ExecutionException e) {
                threads.shutdownNow();
                throw e.getCause() instanceof ChunkyardException known ? known : new IllegalStateException(e.getCause());
            } catch (InterruptedException e) {
                threads.shutdownNow();
                Thread.currentThread().interrupt();
                throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED, e);
            }
        }
    }

    private static void fetch(String path, NewFile file, Replacement replacement, InstantSource clock, LongConsumer meter) {
        try (InputStream content = new CheckedDownload(file.source().get(), file.checksum(), meter)) {
            replacement.add(new ServerFile(path, file.size(), clock.instant().truncatedTo(ChronoUnit.MILLIS)), content);
        } catch (IOException | UncheckedIOException e) {
            throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED, e);
        }
    }

    private void finish(Replacement replacement) {
        try {
            replacement.finish(gone);
        } catch (RuntimeException e) {
            throw new ChunkyardException(ErrorCode.STOPPED_HALFWAY, e);
        }
    }

    private record NewFile(String checksum, long size, Supplier<InputStream> source) {
    }
}
