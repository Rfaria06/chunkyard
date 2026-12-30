package chunkyard.core.world;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.zip.GZIPOutputStream;

/** What Minecraft writes into every world. */
public final class LevelFiles {

    private LevelFiles() {
    }

    /** A level.dat with a few of the many things that are in a real one. */
    public static InputStream level(String name, String version, long lastPlayed) {
        return level(name, version, lastPlayed, "vanilla");
    }

    /** @param brand what has opened the world */
    public static InputStream level(String name, String version, long lastPlayed, String brand) {
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(file))) {
            tag(out, 10, "");
            tag(out, 10, "Data");
            tag(out, 11, "Spawn");
            out.writeInt(2);
            out.writeLong(0);
            tag(out, 9, "ServerBrands");
            out.writeByte(8);
            out.writeInt(1);
            out.writeUTF(brand);
            tag(out, 10, "Version");
            tag(out, 1, "Snapshot");
            out.writeByte(0);
            tag(out, 8, "Name");
            out.writeUTF(version);
            out.writeByte(0);
            tag(out, 4, "LastPlayed");
            out.writeLong(lastPlayed);
            tag(out, 8, "LevelName");
            out.writeUTF(name);
            out.writeByte(0);
            out.writeByte(0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new ByteArrayInputStream(file.toByteArray());
    }

    private static void tag(DataOutputStream out, int type, String name) throws IOException {
        out.writeByte(type);
        out.writeUTF(name);
    }
}
