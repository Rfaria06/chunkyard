package chunkyard.adapter.files;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;

/** Unpacks a zip next to everything that a server has, so that nobody ever sees half of what was in it. */
final class UploadedZip {

    /** Left for the worlds that are played at the same time. */
    private static final long KEEP_FREE = 1L << 30;

    private final Path serverFolder;

    UploadedZip(Path serverFolder) {
        this.serverFolder = serverFolder;
    }

    /**
     * @param folder finds out which folder in the zip matters, with a slash at the end. Empty for the whole zip
     * @param worth  whether to keep a file, by its path in that folder
     */
    void unpack(InputStream upload, Path target, Function<ZipFile, String> folder, Predicate<String> worth) {
        Path work = serverFolder.resolve(".chunkyard").resolve("upload-" + UUID.randomUUID());
        try {
            LocalServerFolders.makeWay(serverFolder, work);
            clearAway(work.getParent());
            try {
                Path arrived = work.resolve("upload.zip");
                Files.copy(upload, arrived);
                Path content = Files.createDirectory(work.resolve("content"));
                // Only names of files with accents are at stake, and with this it never fails because of them.
                try (ZipFile zip = new ZipFile(arrived.toFile(), StandardCharsets.ISO_8859_1)) {
                    unpack(zip, folder.apply(zip), content, worth);
                }
                Files.move(content, target);
            } finally {
                LocalServerFolders.deleteAll(work);
            }
        } catch (IOException e) {
            throw new ChunkyardException(isFull(0) ? ErrorCode.DISK_FULL : ErrorCode.UPLOAD_BROKEN, e);
        }
    }

    /** Whatever Chunkyard left behind because it went down in the middle of an upload. */
    private static void clearAway(Path uploads) throws IOException {
        Instant yesterday = Instant.now().minus(Duration.ofDays(1));
        try (DirectoryStream<Path> all = Files.newDirectoryStream(uploads, "upload-*")) {
            for (Path upload : all) {
                if (Files.getLastModifiedTime(upload).toInstant().isBefore(yesterday)) {
                    LocalServerFolders.deleteAll(upload);
                }
            }
        }
    }

    private void unpack(ZipFile zip, String folder, Path target, Predicate<String> worth) throws IOException {
        List<? extends ZipEntry> files = zip.stream()
                .filter(entry -> !entry.isDirectory())
                .filter(entry -> nameOf(entry).startsWith(folder))
                .filter(entry -> worth.test(nameOf(entry).substring(folder.length())))
                .toList();
        if (isFull(files.stream().mapToLong(ZipEntry::getSize).sum())) {
            throw new ChunkyardException(ErrorCode.DISK_FULL);
        }
        for (ZipEntry entry : files) {
            Path file = target.resolve(nameOf(entry).substring(folder.length())).normalize();
            if (!file.startsWith(target)) {
                throw new IOException(entry.getName() + " leads out of the zip");
            }
            Files.createDirectories(file.getParent());
            try (InputStream content = zip.getInputStream(entry)) {
                Files.copy(content, file);
            }
        }
    }

    /** Some programs on Windows separate folders their own way. */
    static String nameOf(ZipEntry entry) {
        return entry.getName().replace('\\', '/');
    }

    private boolean isFull(long needed) {
        try {
            return Files.getFileStore(serverFolder).getUsableSpace() - needed < KEEP_FREE;
        } catch (IOException e) {
            return false;
        }
    }
}
