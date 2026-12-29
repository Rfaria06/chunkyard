package chunkyard.core.server;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import chunkyard.core.server.port.ServerFolders;

/** Files in a server's folder that hold a name and a value in every line. */
public final class PropertyFiles {

    private final ServerFolders folders;

    public PropertyFiles(ServerFolders folders) {
        this.folders = folders;
    }

    /** Empty if there is no such file, or if somebody edited it by hand and broke it. Minecraft does the same. */
    public Properties read(ServerId server, String path) {
        return folders.read(server, path).map(PropertyFiles::parse).orElseGet(Properties::new);
    }

    /** Empty if somebody broke it. */
    static Properties parse(String content) {
        Properties read = new Properties();
        try {
            read.load(new StringReader(content));
        } catch (IOException | IllegalArgumentException e) {
            read.clear();
        }
        return read;
    }

    public void write(ServerId server, String path, Properties properties) {
        ByteArrayOutputStream written = new ByteArrayOutputStream();
        try {
            // Into a stream and not a writer, because only that escapes letters old servers cannot read.
            properties.store(written, null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        folders.write(server, path, written.toString(StandardCharsets.ISO_8859_1));
    }
}
