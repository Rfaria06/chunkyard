package chunkyard.adapter.files;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.ServerFolders.ServerFile;
import chunkyard.core.server.port.ServerFolders.Zip;

/** Reads the list at the end of a zip, so that nobody has to unpack all of it to find out what is in there. */
final class LocalZip implements Zip {

    private final ZipFile zip;
    private final Map<String, ZipEntry> entries = new HashMap<>();
    private final List<ServerFile> files = new ArrayList<>();

    LocalZip(Path path) {
        try {
            // Only names of files with accents are at stake, and with this it never fails because of them.
            zip = new ZipFile(path.toFile(), StandardCharsets.ISO_8859_1);
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.UPLOAD_BROKEN, e);
        }
        zip.stream().filter(entry -> !entry.isDirectory()).forEach(entry -> {
            String name = UploadedZip.nameOf(entry);
            if (entries.put(name, entry) == null) {
                Instant modified = entry.getLastModifiedTime() == null ? Instant.EPOCH
                        : entry.getLastModifiedTime().toInstant().truncatedTo(ChronoUnit.MILLIS);
                files.add(new ServerFile(name, Math.max(0, entry.getSize()), modified));
            }
        });
    }

    @Override
    public List<ServerFile> files() {
        return files;
    }

    @Override
    public InputStream open(String path) {
        try {
            return zip.getInputStream(entries.get(path));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() {
        try {
            zip.close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
