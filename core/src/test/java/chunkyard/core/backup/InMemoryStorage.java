package chunkyard.core.backup;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Supplier;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.backup.port.BackupStorage;

public final class InMemoryStorage implements BackupStorage {

    final Map<String, byte[]> kept = new ConcurrentSkipListMap<>();
    volatile boolean reachable = true;
    boolean besideWorlds;

    @Override
    public Map<String, Long> list(String beginning) {
        requireReachable();
        Map<String, Long> found = new TreeMap<>();
        kept.forEach((name, content) -> {
            if (name.startsWith(beginning)) {
                found.put(name, (long) content.length);
            }
        });
        return found;
    }

    @Override
    public void save(String name, long size, Supplier<InputStream> content) {
        requireReachable();
        try (InputStream in = content.get()) {
            kept.put(name, in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public InputStream open(String name) {
        requireReachable();
        return new ByteArrayInputStream(kept.get(name));
    }

    @Override
    public void delete(String name) {
        requireReachable();
        kept.remove(name);
    }

    @Override
    public BackupPlace place() {
        return new BackupPlace("memory", besideWorlds);
    }

    private void requireReachable() {
        if (!reachable) {
            throw new ChunkyardException(ErrorCode.BACKUPS_UNREACHABLE);
        }
    }
}
