package chunkyard.internet;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/** Reads small files out of a large zip on the internet, without downloading the rest of it. */
public final class RemoteZip {

    /** The end of a zip, which can be followed by a comment. */
    private static final int END = 0x06054b50;
    private static final int END_SIZE = 22;
    private static final int LONGEST_COMMENT = 0xffff;
    /** What the list at the end says about every file. */
    private static final int LISTED_SIZE = 46;
    /** What stands in front of the content of every file. */
    private static final int FILE_SIZE = 30;
    private static final int COMPRESSED = 8;

    private final Web web;
    private final URI address;
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    /** Reads which files there are. */
    public RemoteZip(Web web, URI address, long size) throws IOException {
        this.web = web;
        this.address = address;
        ByteBuffer end = part(Math.max(0, size - END_SIZE - LONGEST_COMMENT), size);
        int at = end.limit() - END_SIZE;
        while (at >= 0 && end.getInt(at) != END) {
            at--;
        }
        if (at < 0) {
            throw new IOException(address + " is no zip");
        }
        long listSize = Integer.toUnsignedLong(end.getInt(at + 12));
        long listStart = Integer.toUnsignedLong(end.getInt(at + 16));
        ByteBuffer list = part(listStart, listStart + listSize);
        while (list.remaining() >= LISTED_SIZE) {
            int entry = list.position();
            byte[] name = new byte[Short.toUnsignedInt(list.getShort(entry + 28))];
            list.get(entry + LISTED_SIZE, name);
            entries.put(new String(name, StandardCharsets.UTF_8), new Entry(Integer.toUnsignedLong(list.getInt(entry + 42)),
                    Integer.toUnsignedLong(list.getInt(entry + 20)), list.getShort(entry + 10) == COMPRESSED));
            list.position(entry + LISTED_SIZE + name.length + Short.toUnsignedInt(list.getShort(entry + 30))
                    + Short.toUnsignedInt(list.getShort(entry + 32)));
        }
    }

    public Set<String> names() {
        return Set.copyOf(entries.keySet());
    }

    /** Empty if there is no such file in it. */
    public Optional<byte[]> read(String file) throws IOException {
        Entry entry = entries.get(file);
        return entry == null ? Optional.empty() : Optional.of(content(entry));
    }

    private byte[] content(Entry entry) throws IOException {
        ByteBuffer head = part(entry.start(), entry.start() + FILE_SIZE);
        long from = entry.start() + FILE_SIZE + Short.toUnsignedInt(head.getShort(26))
                + Short.toUnsignedInt(head.getShort(28));
        InputStream content = web.get(address, from, from + entry.length());
        try (InputStream in = entry.compressed() ? new InflaterInputStream(content, new Inflater(true)) : content) {
            return in.readAllBytes();
        }
    }

    private ByteBuffer part(long from, long to) throws IOException {
        try (InputStream in = web.get(address, from, to)) {
            byte[] bytes = in.readNBytes(Math.toIntExact(to - from));
            if (bytes.length < to - from) {
                throw new EOFException(address + " ends too early");
            }
            return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        }
    }

    /** @param length of the content as it is in the zip */
    private record Entry(long start, long length, boolean compressed) {
    }
}
