package chunkyard.adapter.files;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;

/**
 * Finds the world in whatever people zip: the world itself, a folder around it, or a whole server. Everything happens in
 * a folder next to the worlds, so that nobody ever sees half a world.
 */
final class UploadedWorld {

    private static final String LEVEL = "level.dat";
    /** Left for the worlds that are played at the same time. */
    private static final long KEEP_FREE = 1L << 30;

    private final Path serverFolder;

    UploadedWorld(Path serverFolder) {
        this.serverFolder = serverFolder;
    }

    void unpack(InputStream upload, Path target) {
        Path work = serverFolder.resolve(".chunkyard").resolve("upload-" + UUID.randomUUID());
        try {
            LocalServerFolders.makeWay(serverFolder, work);
            clearAway(work.getParent());
            try {
                Path arrived = work.resolve("upload.zip");
                Files.copy(upload, arrived);
                Path world = work.resolve("world");
                // Only names of files with accents are at stake, and with this it never fails because of them.
                try (ZipFile zip = new ZipFile(arrived.toFile(), StandardCharsets.ISO_8859_1)) {
                    unpack(zip, world);
                }
                Files.move(world, target);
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

    private void unpack(ZipFile zip, Path world) throws IOException {
        String folder = folderOfWorld(zip);
        List<? extends ZipEntry> files = zip.stream()
                .filter(entry -> !entry.isDirectory())
                .filter(entry -> nameOf(entry).startsWith(folder))
                .filter(entry -> isWorthKeeping(nameOf(entry).substring(folder.length())))
                .toList();
        if (isFull(files.stream().mapToLong(ZipEntry::getSize).sum())) {
            throw new ChunkyardException(ErrorCode.DISK_FULL);
        }
        for (ZipEntry entry : files) {
            Path file = world.resolve(nameOf(entry).substring(folder.length())).normalize();
            if (!file.startsWith(world)) {
                throw new IOException(entry.getName() + " leads out of the world");
            }
            Files.createDirectories(file.getParent());
            try (InputStream content = zip.getInputStream(entry)) {
                Files.copy(content, file);
            }
        }
    }

    /** With a slash at the end, or empty if the zip is the world itself. The one that is the least deep wins. */
    private static String folderOfWorld(ZipFile zip) {
        try (Stream<? extends ZipEntry> entries = zip.stream()) {
            return entries.map(UploadedWorld::nameOf)
                    .filter(name -> name.equals(LEVEL) || name.endsWith("/" + LEVEL))
                    .filter(UploadedWorld::isWorthKeeping)
                    .map(name -> name.substring(0, name.length() - LEVEL.length()))
                    .min(Comparator.<String>comparingLong(folder -> folder.chars().filter(c -> c == '/').count())
                            // Some servers keep the Nether and the End in folders of their own.
                            .thenComparing(folder -> folder.endsWith("_nether/") || folder.endsWith("_the_end/"))
                            .thenComparing(Comparator.naturalOrder()))
                    .orElseThrow(() -> new ChunkyardException(ErrorCode.WORLD_MISSING));
        }
    }

    /** Some programs on Windows separate folders their own way. */
    private static String nameOf(ZipEntry entry) {
        return entry.getName().replace('\\', '/');
    }

    /** macOS adds files of its own, and the lock belongs to the computer the world comes from. */
    private static boolean isWorthKeeping(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        return !path.startsWith("__MACOSX/") && !name.startsWith("._") && !name.equals(".DS_Store")
                && !path.equals("session.lock");
    }

    private boolean isFull(long needed) {
        try {
            return Files.getFileStore(serverFolder).getUsableSpace() - needed < KEEP_FREE;
        } catch (IOException e) {
            return false;
        }
    }
}
