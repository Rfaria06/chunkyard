package chunkyard.adapter.files;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.ServerFolders.Replacement;
import chunkyard.core.server.port.ServerFolders.ServerFile;

/** Collects the new files inside the server's folder, because moving them is then only a matter of names. */
final class LocalReplacement implements Replacement {

    private final Path folder;
    private final Path collected;
    private final Map<Path, Path> targets = new LinkedHashMap<>();
    private final AtomicInteger started = new AtomicInteger();

    LocalReplacement(Path folder) {
        this.folder = folder;
        this.collected = folder.resolve(".chunkyard").resolve("new");
        close();
        try {
            LocalServerFolders.makeWay(folder, collected);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void add(ServerFile file, InputStream content) {
        Path target = inside(file.path());
        Path waiting = collected.resolve(String.valueOf(started.getAndIncrement()));
        try {
            Files.copy(content, waiting);
            Files.setLastModifiedTime(waiting, FileTime.from(file.modified()));
            synchronized (targets) {
                targets.put(waiting, target);
            }
        } catch (IOException e) {
            throw LocalServerFolders.isFull(folder) ? new ChunkyardException(ErrorCode.DISK_FULL, e) : new UncheckedIOException(e);
        }
    }

    @Override
    public void finish(Collection<String> delete) {
        try {
            Set<Path> changed = new HashSet<>(targets.values());
            for (String path : delete) {
                Path file = inside(path);
                Files.deleteIfExists(file);
                changed.add(file);
            }
            for (Map.Entry<Path, Path> move : targets.entrySet()) {
                LocalServerFolders.makeWay(folder, move.getValue().getParent());
                Files.move(move.getKey(), move.getValue(), StandardCopyOption.REPLACE_EXISTING);
            }
            for (Path top : changed.stream().map(file -> folder.resolve(folder.relativize(file).getName(0)))
                    .collect(Collectors.toSet())) {
                deleteEmptyFolders(top);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * No list of files has them, but they matter: an older Minecraft does not open a world anymore in which a newer one has
     * left some.
     */
    private static void deleteEmptyFolders(Path top) throws IOException {
        if (!Files.isDirectory(top, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        Files.walkFileTree(top, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult postVisitDirectory(Path visited, IOException e) throws IOException {
                try {
                    Files.delete(visited);
                } catch (DirectoryNotEmptyException full) {
                    // Something is in there that belongs to the server.
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private Path inside(String path) {
        Path file = folder.resolve(path).normalize();
        if (!file.startsWith(folder) || file.equals(folder)) {
            throw new IllegalArgumentException(path + " leads out of the server's folder");
        }
        return file;
    }

    @Override
    public void close() {
        try {
            if (Files.exists(collected)) {
                LocalServerFolders.deleteAll(collected);
                deleteEmptyFolders(collected.getParent());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
