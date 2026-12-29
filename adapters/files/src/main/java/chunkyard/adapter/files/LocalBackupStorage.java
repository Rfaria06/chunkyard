package chunkyard.adapter.files;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.backup.BackupPlace;
import chunkyard.core.backup.port.BackupStorage;
import io.smallrye.common.annotation.Identifier;

/**
 * Keeps backups in {@code backups} inside Chunkyard's data folder. Whoever wants them on another disk mounts it
 * right there.
 */
@ApplicationScoped
@Identifier("disk")
class LocalBackupStorage implements BackupStorage {

    /** A full disk would also keep the servers from saving their worlds, so this much is always left. */
    private static final long LEFT_FREE = 1L << 30;

    private final Path dataFolder;
    private final Path folder;
    private final Path unfinished;
    private final long leftFree;

    @Inject
    LocalBackupStorage(@ConfigProperty(name = "chunkyard.data-dir", defaultValue = "/data") Path dataFolder) {
        this(dataFolder, LEFT_FREE);
    }

    LocalBackupStorage(Path dataFolder, long leftFree) {
        this.dataFolder = dataFolder;
        this.folder = dataFolder.resolve("backups");
        this.unfinished = folder.resolve("unfinished");
        this.leftFree = leftFree;
        clearUnfinished();
    }

    /** What an earlier Chunkyard was writing when it went down. */
    private void clearUnfinished() {
        try (Stream<Path> parts = Files.list(unfinished)) {
            parts.forEach(LocalBackupStorage::deleteQuietly);
        } catch (IOException e) {
            // Usually the folder does not exist yet. Otherwise the next backup will say what is wrong.
        }
    }

    @Override
    public Map<String, Long> list(String beginning) {
        Map<String, Long> found = new HashMap<>();
        try {
            Files.createDirectories(folder);
            Path start = folder.resolve(beginning);
            if (Files.exists(start)) {
                Files.walkFileTree(start, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                        // Some systems add hidden files of their own, such as macOS on a USB disk.
                        if (attributes.isRegularFile() && !file.getFileName().toString().startsWith(".")) {
                            found.put(folder.relativize(file).toString(), attributes.size());
                        }
                        return FileVisitResult.CONTINUE;
                    }
                });
            }
            return found;
        } catch (IOException e) {
            throw problem(e);
        }
    }

    @Override
    public void save(String name, long size, Supplier<InputStream> content) {
        Path file = folder.resolve(name);
        Path part = unfinished.resolve(UUID.randomUUID().toString());
        try {
            Files.createDirectories(unfinished);
            Files.createDirectories(file.getParent());
            if (Files.getFileStore(folder).getUsableSpace() - size < leftFree) {
                throw new ChunkyardException(ErrorCode.DISK_FULL);
            }
            try (InputStream in = content.get();
                    FileChannel out = FileChannel.open(part, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                in.transferTo(Channels.newOutputStream(out));
                // Otherwise a power cut could leave an empty file under the right name.
                out.force(true);
            }
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw problem(e);
        } finally {
            deleteQuietly(part);
        }
    }

    @Override
    public InputStream open(String name) {
        try {
            return Files.newInputStream(folder.resolve(name));
        } catch (NoSuchFileException e) {
            return InputStream.nullInputStream();
        } catch (IOException e) {
            throw problem(e);
        }
    }

    @Override
    public void delete(String name) {
        try {
            Files.deleteIfExists(folder.resolve(name));
        } catch (IOException e) {
            throw problem(e);
        }
    }

    @Override
    public BackupPlace place() {
        try {
            Files.createDirectories(folder);
            return new BackupPlace(folder.toString(), deviceOf(folder).equals(deviceOf(dataFolder)));
        } catch (IOException e) {
            throw problem(e);
        }
    }

    /** Two volumes on one disk have the same number, while the names of their file stores differ. */
    private static Object deviceOf(Path path) throws IOException {
        return Files.getAttribute(path, "unix:dev");
    }

    private static ChunkyardException problem(IOException e) {
        return new ChunkyardException(ErrorCode.BACKUPS_UNREACHABLE, e);
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            // It only takes up space until the next start.
        }
    }
}
