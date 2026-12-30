package chunkyard.adapter.files;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerFolders;

/** Keeps the folder of each server in {@code servers} inside Chunkyard's data folder, where runtimes look for it. */
@ApplicationScoped
class LocalServerFolders implements ServerFolders {

    /** Below this, a file could not be written because of the space, whatever the system calls it. */
    private static final long NOTHING_LEFT = 16 << 20;

    private final Path servers;

    LocalServerFolders(@ConfigProperty(name = "chunkyard.data-dir", defaultValue = "/data") Path dataFolder) {
        this.servers = dataFolder.resolve("servers");
    }

    @Override
    public boolean contains(ServerId server, String path) {
        return Files.exists(resolve(server, path));
    }

    /** Servers before Minecraft 1.20 write some files in another encoding, and what does not fit is replaced. */
    @Override
    public Optional<String> read(ServerId server, String path) {
        return open(server, path).map(file -> {
            try (file) {
                return new String(file.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    @Override
    public void write(ServerId server, String path, String content) {
        try {
            Path file = resolve(server, path);
            makeWay(folderOf(server), file.getParent());
            Path unfinished = unfinished(file);
            Files.deleteIfExists(unfinished);
            // Fails if a mod has put a link there right now, which could lead anywhere.
            Files.writeString(unfinished, content, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void save(ServerId server, String path, InputStream content) {
        Path file = resolve(server, path);
        Path unfinished = unfinished(file);
        try {
            makeWay(folderOf(server), file.getParent());
            Files.copy(content, unfinished, StandardCopyOption.REPLACE_EXISTING);
            Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            deleteIfThere(unfinished);
            throw new ChunkyardException(isFull(folderOf(server)) ? ErrorCode.DISK_FULL : ErrorCode.UPLOAD_BROKEN, e);
        }
    }

    /** A folder disappears at once, although it can take a while until everything in it is deleted. */
    @Override
    public void delete(ServerId server, String path) {
        Path gone = resolve(server, path);
        try {
            if (!Files.isDirectory(gone, LinkOption.NOFOLLOW_LINKS)) {
                Files.deleteIfExists(gone);
                return;
            }
            Path waiting = resolve(server, ".chunkyard/" + UUID.randomUUID());
            makeWay(folderOf(server), waiting.getParent());
            Files.move(gone, waiting);
            deleteAll(waiting);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void deleteAll(ServerId server) {
        Path folder = folderOf(server);
        try {
            if (Files.exists(folder)) {
                deleteAll(folder);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void unpackWorld(ServerId server, String folder, InputStream zip) {
        new UploadedZip(folderOf(server)).unpack(zip, resolve(server, folder), UploadedWorld::folderIn,
                UploadedWorld::isWorthKeeping);
    }

    @Override
    public void unpack(ServerId server, String folder, InputStream zip) {
        new UploadedZip(folderOf(server)).unpack(zip, resolve(server, folder), _ -> "", _ -> true);
    }

    @Override
    public Zip openZip(ServerId server, String path) {
        return new LocalZip(resolve(server, path));
    }

    @Override
    public List<ServerId> all() {
        if (!Files.exists(servers)) {
            return List.of();
        }
        try (Stream<Path> found = Files.list(servers)) {
            return found.filter(Files::isDirectory)
                    .flatMap(folder -> idOf(folder.getFileName().toString()).stream())
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Empty for a folder that somebody else has put there. */
    private static Optional<ServerId> idOf(String name) {
        try {
            return Optional.of(new ServerId(UUID.fromString(name)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    @Override
    public List<ServerFile> files(ServerId server) {
        Path folder = folderOf(server);
        List<ServerFile> files = new ArrayList<>();
        if (!Files.exists(folder)) {
            return files;
        }
        try {
            Files.walkFileTree(folder, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    if (attributes.isRegularFile()) {
                        files.add(new ServerFile(folder.relativize(file).toString(), attributes.size(),
                                Instant.ofEpochMilli(attributes.lastModifiedTime().toMillis())));
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) throws IOException {
                    if (e instanceof NoSuchFileException) {
                        // The server has just deleted it.
                        return FileVisitResult.CONTINUE;
                    }
                    throw e;
                }
            });
            return files;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Optional<InputStream> open(ServerId server, String path) {
        Path folder = folderOf(server);
        Path file = resolve(server, path);
        try {
            Path parent = file.getParent();
            if (!parent.toRealPath().equals(folder.toRealPath().resolve(folder.relativize(parent)).normalize())) {
                return Optional.empty();
            }
            return Optional.of(Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS));
        } catch (NoSuchFileException e) {
            return Optional.empty();
        } catch (IOException e) {
            if (Files.isSymbolicLink(file)) {
                return Optional.empty();
            }
            throw new UncheckedIOException(e);
        }
    }

    /** The folder is only there once somebody has created a server. */
    @Override
    public long freeSpace() {
        Path folder = servers.toAbsolutePath();
        while (!Files.exists(folder)) {
            folder = folder.getParent();
        }
        try {
            return Files.getFileStore(folder).getUsableSpace();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Replacement replaceFiles(ServerId server) {
        return new LocalReplacement(folderOf(server));
    }

    static void deleteAll(Path folder) throws IOException {
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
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
    }

    /** Creates the folders up to this one. A link among them could lead to another server, so it has to go. */
    static void makeWay(Path folder, Path parent) throws IOException {
        Files.createDirectories(folder);
        Path way = folder;
        for (Path next : folder.relativize(parent)) {
            way = way.resolve(next);
            if (!Files.isDirectory(way, LinkOption.NOFOLLOW_LINKS)) {
                Files.deleteIfExists(way);
                Files.createDirectory(way);
            }
        }
    }

    private Path folderOf(ServerId server) {
        return servers.resolve(server.toString());
    }

    private Path resolve(ServerId server, String path) {
        Path folder = folderOf(server);
        Path file = folder.resolve(path).normalize();
        if (!file.startsWith(folder)) {
            throw new IllegalArgumentException(path + " leads out of the server's folder");
        }
        return file;
    }

    private static Path unfinished(Path file) {
        return file.resolveSibling(file.getFileName() + ".unfinished");
    }

    private static void deleteIfThere(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            // The next attempt replaces it.
        }
    }

    static boolean isFull(Path folder) {
        try {
            return Files.getFileStore(folder).getUsableSpace() < NOTHING_LEFT;
        } catch (IOException e) {
            return false;
        }
    }
}
