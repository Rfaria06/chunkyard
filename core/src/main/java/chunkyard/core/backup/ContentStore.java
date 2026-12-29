package chunkyard.core.backup;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.backup.port.BackupStorage;

/**
 * Keeps the content of files under its own checksum, so that the same content is only stored once, no matter in how
 * many backups and servers it is. Content that turned out to be damaged is only marked as such, because it may just
 * have been read badly, and is stored again as soon as a server still has it.
 */
final class ContentStore {

    private static final String CONTENT = "files/";
    private static final String DAMAGED = "damaged/";

    private final BackupStorage storage;

    ContentStore(BackupStorage storage) {
        this.storage = storage;
    }

    /** Everything that is stored, with its size. */
    Map<String, Long> all() {
        Map<String, Long> all = new HashMap<>();
        storage.list(CONTENT).forEach((name, size) -> all.put(name.substring(name.lastIndexOf('/') + 1), size));
        return all;
    }

    Set<String> damaged() {
        Set<String> damaged = new HashSet<>();
        storage.list(DAMAGED).keySet().forEach(name -> damaged.add(name.substring(DAMAGED.length())));
        return damaged;
    }

    /** Returns false if the source no longer has this content. */
    boolean save(String content, long size, Supplier<InputStream> source) {
        AtomicReference<VerifiedStream> last = new AtomicReference<>();
        try {
            storage.save(name(content), size, () -> {
                last.set(new VerifiedStream(source.get(), content, size, read -> {
                }));
                return last.get();
            });
            return true;
        } catch (RuntimeException e) {
            if (last.get() != null && last.get().isWrong()) {
                return false;
            }
            throw e;
        }
    }

    VerifiedStream open(String content, long size, IntConsumer progress) {
        return new VerifiedStream(storage.open(name(content)), content, size, progress);
    }

    boolean isIntact(String content, long size, IntConsumer progress) {
        try (VerifiedStream stored = open(content, size, progress)) {
            byte[] buffer = new byte[1 << 16];
            while (stored.read(buffer) >= 0) {
                // Reading is all it takes.
            }
            return true;
        } catch (IOException e) {
            // Fails if the whole storage is gone, which says nothing about this content.
            storage.list(name(content));
            return false;
        }
    }

    void markDamaged(String content) {
        storage.save(DAMAGED + content, 0, InputStream::nullInputStream);
    }

    void markIntact(String content) {
        storage.delete(DAMAGED + content);
    }

    void delete(String content) {
        storage.delete(name(content));
        markIntact(content);
    }

    private static String name(String content) {
        return CONTENT + content.substring(0, 2) + "/" + content;
    }

    /** Says whether it was the stored content that ended the work, or passes the exception on. */
    static RuntimeException problem(VerifiedStream stored, UncheckedIOException cause) {
        if (stored.isWrong()) {
            return new ChunkyardException(ErrorCode.BACKUP_DAMAGED, cause);
        }
        return stored.isUnreadable() ? new ChunkyardException(ErrorCode.BACKUPS_UNREACHABLE, cause) : cause;
    }
}
