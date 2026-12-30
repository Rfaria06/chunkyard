package chunkyard.core.server;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.ServerFolders;

public final class InMemoryFolders implements ServerFolders {

    private final Map<ServerId, Map<String, Entry>> folders = new HashMap<>();
    private long writes;
    /** Hears about every file before it is opened. */
    public Consumer<String> beforeOpening = path -> {
    };
    public int opened;
    public boolean breaksWhileFinishing;
    public long freeSpace = Long.MAX_VALUE;

    @Override
    public synchronized boolean contains(ServerId server, String path) {
        return folder(server).keySet().stream().anyMatch(file -> file.equals(path) || file.startsWith(path + "/"));
    }

    @Override
    public synchronized Optional<String> read(ServerId server, String path) {
        return Optional.ofNullable(folder(server).get(path))
                .map(entry -> new String(entry.content(), StandardCharsets.UTF_8));
    }

    /** Every write has a later time than the one before, as on a disk. */
    @Override
    public synchronized void write(ServerId server, String path, String content) {
        put(server, path, content.getBytes(StandardCharsets.UTF_8), Instant.ofEpochMilli(++writes));
    }

    @Override
    public synchronized void save(ServerId server, String path, InputStream content) {
        put(server, path, readAll(content), Instant.ofEpochMilli(++writes));
    }

    @Override
    public synchronized void delete(ServerId server, String path) {
        folder(server).keySet().removeIf(file -> file.equals(path) || file.startsWith(path + "/"));
    }

    @Override
    public synchronized void deleteAll(ServerId server) {
        folders.remove(server);
    }

    /** Takes any upload as the content of the world's level.dat. */
    @Override
    public synchronized void unpackWorld(ServerId server, String folder, InputStream zip) {
        put(server, folder + "/level.dat", readAll(zip), Instant.ofEpochMilli(++writes));
    }

    @Override
    public synchronized void unpack(ServerId server, String folder, InputStream zip) {
        try (ZipInputStream entries = new ZipInputStream(zip)) {
            for (ZipEntry entry = entries.getNextEntry(); entry != null; entry = entries.getNextEntry()) {
                put(server, folder + "/" + entry.getName(), entries.readAllBytes(), Instant.ofEpochMilli(++writes));
            }
            // What comes after the last one is part of the checksum as well.
            zip.transferTo(OutputStream.nullOutputStream());
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.UPLOAD_BROKEN, e);
        }
    }

    @Override
    public synchronized Zip openZip(ServerId server, String path) {
        Map<String, byte[]> contents = new TreeMap<>();
        try (ZipInputStream entries = new ZipInputStream(new ByteArrayInputStream(folder(server).get(path).content()))) {
            for (ZipEntry entry = entries.getNextEntry(); entry != null; entry = entries.getNextEntry()) {
                contents.put(entry.getName(), entries.readAllBytes());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (contents.isEmpty()) {
            throw new ChunkyardException(ErrorCode.UPLOAD_BROKEN);
        }
        return new Zip() {
            @Override
            public List<ServerFile> files() {
                return contents.entrySet().stream()
                        .map(file -> new ServerFile(file.getKey(), file.getValue().length, Instant.EPOCH)).toList();
            }

            @Override
            public InputStream open(String name) {
                return new ByteArrayInputStream(contents.get(name));
            }

            @Override
            public void close() {
            }
        };
    }

    @Override
    public synchronized List<ServerId> all() {
        return List.copyOf(folders.keySet());
    }

    @Override
    public synchronized List<ServerFile> files(ServerId server) {
        return folder(server).entrySet().stream()
                .map(file -> new ServerFile(file.getKey(), file.getValue().content().length, file.getValue().modified()))
                .toList();
    }

    @Override
    public Optional<InputStream> open(ServerId server, String path) {
        beforeOpening.accept(path);
        synchronized (this) {
            opened++;
            return Optional.ofNullable(folder(server).get(path)).map(entry -> new ByteArrayInputStream(entry.content()));
        }
    }

    @Override
    public long freeSpace() {
        return freeSpace;
    }

    @Override
    public Replacement replaceFiles(ServerId server) {
        Map<String, Entry> collected = new ConcurrentHashMap<>();
        return new Replacement() {
            @Override
            public void add(ServerFile file, InputStream content) {
                collected.put(file.path(), new Entry(readAll(content), file.modified()));
            }

            @Override
            public void finish(Collection<String> delete) {
                if (breaksWhileFinishing) {
                    throw new IllegalStateException("The disk is broken");
                }
                delete.forEach(path -> InMemoryFolders.this.delete(server, path));
                collected.forEach((path, entry) -> put(server, path, entry.content(), entry.modified()));
            }

            @Override
            public void close() {
                collected.clear();
            }
        };
    }

    private synchronized void put(ServerId server, String path, byte[] content, Instant modified) {
        folder(server).put(path, new Entry(content, modified));
    }

    private Map<String, Entry> folder(ServerId server) {
        return folders.computeIfAbsent(server, id -> new TreeMap<>());
    }

    private static byte[] readAll(InputStream content) {
        try {
            return content.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private record Entry(byte[] content, Instant modified) {
    }
}
