package chunkyard.adapter.files;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.ServerFolders.Replacement;
import chunkyard.core.server.port.ServerFolders.ServerFile;

/** Collects the new files inside the server's folder, because moving them is then only a matter of names. */
final class LocalReplacement implements Replacement {

    /** Below this, a file could not be written because of the space, whatever the system calls it. */
    private static final long NOTHING_LEFT = 16 << 20;

    private final Path folder;
    private final Path collected;
    private final Map<Path, Path> targets = new LinkedHashMap<>();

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
        Path waiting = collected.resolve(String.valueOf(targets.size()));
        try {
            Files.copy(content, waiting);
            Files.setLastModifiedTime(waiting, FileTime.from(file.modified()));
            targets.put(waiting, target);
        } catch (IOException e) {
            throw isFull() ? new ChunkyardException(ErrorCode.DISK_FULL, e) : new UncheckedIOException(e);
        }
    }

    @Override
    public void finish(Collection<String> delete) {
        try {
            for (String path : delete) {
                Path file = inside(path);
                Files.deleteIfExists(file);
                deleteIfEmpty(file.getParent());
            }
            for (Map.Entry<Path, Path> move : targets.entrySet()) {
                LocalServerFolders.makeWay(folder, move.getValue().getParent());
                Files.move(move.getKey(), move.getValue(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void deleteIfEmpty(Path parent) throws IOException {
        for (Path empty = parent; !empty.equals(folder); empty = empty.getParent()) {
            try {
                Files.deleteIfExists(empty);
            } catch (DirectoryNotEmptyException e) {
                return;
            }
        }
    }

    private Path inside(String path) {
        Path file = folder.resolve(path).normalize();
        if (!file.startsWith(folder) || file.equals(folder)) {
            throw new IllegalArgumentException(path + " leads out of the server's folder");
        }
        return file;
    }

    private boolean isFull() {
        try {
            return Files.getFileStore(folder).getUsableSpace() < NOTHING_LEFT;
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public void close() {
        try {
            if (Files.exists(collected)) {
                Files.walkFileTree(collected, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                        Files.delete(file);
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult postVisitDirectory(Path empty, IOException e) throws IOException {
                        Files.delete(empty);
                        return FileVisitResult.CONTINUE;
                    }
                });
                deleteIfEmpty(collected.getParent());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
