package chunkyard.core.world;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.zip.GZIPInputStream;

/**
 * What a world says about itself in its file level.dat.
 *
 * @param name    what its owner called it
 * @param version the last Minecraft that played it. Empty before Minecraft 1.9, which did not write it down
 */
record LevelFile(Optional<String> name, Optional<String> version, Optional<Instant> lastPlayed) {

    static final String NAME = "level.dat";
    static final LevelFile NOTHING = new LevelFile(Optional.empty(), Optional.empty(), Optional.empty());

    private static final int DEEPEST = 512;

    /** @throws IOException if it is no such file */
    static LevelFile read(InputStream file) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(file))) {
            if (in.readByte() != 10) {
                throw new IOException("This is no level.dat");
            }
            in.readUTF();
            Map<?, ?> data = in(readCompound(in, 0), "Data");
            return new LevelFile(
                    Optional.ofNullable(data.get("LevelName")).map(String::valueOf),
                    Optional.ofNullable(in(data, "Version").get("Name")).map(String::valueOf),
                    data.get("LastPlayed") instanceof Long millis
                            ? Optional.of(Instant.ofEpochMilli(millis))
                            : Optional.empty());
        }
    }

    private static Map<?, ?> in(Map<?, ?> compound, String name) {
        return compound.get(name) instanceof Map<?, ?> inner ? inner : Map.of();
    }

    private static Map<String, Object> readCompound(DataInputStream in, int depth) throws IOException {
        Map<String, Object> compound = new HashMap<>();
        for (int type = in.readByte(); type != 0; type = in.readByte()) {
            String name = in.readUTF();
            Object value = readValue(in, type, depth + 1);
            if (value != null) {
                compound.put(name, value);
            }
        }
        return compound;
    }

    /** Returns nothing for the kinds of values that nobody asks for here. */
    private static Object readValue(DataInputStream in, int type, int depth) throws IOException {
        if (depth > DEEPEST) {
            throw new IOException("Nobody would build a level.dat like this");
        }
        switch (type) {
            case 1 -> in.skipNBytes(1);
            case 2 -> in.skipNBytes(2);
            case 3, 5 -> in.skipNBytes(4);
            case 4 -> {
                return in.readLong();
            }
            case 6 -> in.skipNBytes(8);
            case 7 -> in.skipNBytes(in.readInt());
            case 8 -> {
                return in.readUTF();
            }
            case 9 -> {
                int kind = in.readByte();
                for (int left = in.readInt(); left > 0; left--) {
                    readValue(in, kind, depth + 1);
                }
            }
            case 10 -> {
                return readCompound(in, depth);
            }
            case 11 -> in.skipNBytes(4L * in.readInt());
            case 12 -> in.skipNBytes(8L * in.readInt());
            default -> throw new IOException("This is no level.dat");
        }
        return null;
    }
}
