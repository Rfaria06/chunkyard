package chunkyard.adapter.files;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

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
            Files.createDirectories(file.getParent());
            Path unfinished = unfinished(file);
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
            Files.createDirectories(file.getParent());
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

    private Path resolve(ServerId server, String path) {
        Path folder = servers.resolve(server.toString());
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
