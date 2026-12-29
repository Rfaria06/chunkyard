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
import java.nio.file.attribute.BasicFileAttributes;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerFolders;

/** Keeps the folder of each server in {@code servers} inside Chunkyard's data folder, where runtimes look for it. */
@ApplicationScoped
class LocalServerFolders implements ServerFolders {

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
        try {
            return Optional.of(new String(Files.readAllBytes(resolve(server, path)), StandardCharsets.UTF_8));
        } catch (NoSuchFileException e) {
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void write(ServerId server, String path, String content) {
        try {
            Path file = resolve(server, path);
            makeWay(folderOf(server), file.getParent());
            Path unfinished = unfinished(file);
            Files.deleteIfExists(unfinished);
            Files.writeString(unfinished, content);
            Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void save(ServerId server, String path, InputStream content, String sha1) {
        Path file = resolve(server, path);
        Path unfinished = unfinished(file);
        try {
            makeWay(folderOf(server), file.getParent());
            DigestInputStream download = new DigestInputStream(content, sha1());
            Files.copy(download, unfinished, StandardCopyOption.REPLACE_EXISTING);
            String received = HexFormat.of().formatHex(download.getMessageDigest().digest());
            if (!received.equalsIgnoreCase(sha1)) {
                throw new IOException("The download has the checksum " + received + " and not " + sha1);
            }
            Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED, e);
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
    public void unpackWorld(ServerId server, String folder, InputStream zip) {
        new UploadedWorld(folderOf(server)).unpack(zip, resolve(server, folder));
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

    private static MessageDigest sha1() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
