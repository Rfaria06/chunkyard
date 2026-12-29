package chunkyard.core.server;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.LongConsumer;

/** Tells how much was read, and fails at the end if it is not what its source has promised. */
public final class CheckedDownload extends FilterInputStream {

    private final String checksum;
    private final MessageDigest digest;
    private final LongConsumer progress;
    private boolean ended;

    /**
     * @param checksum SHA-1, SHA-256 or SHA-512
     * @param progress hears after every read how many bytes it was
     */
    public CheckedDownload(InputStream in, String checksum, LongConsumer progress) {
        super(in);
        this.checksum = checksum;
        this.digest = digest(switch (checksum.length()) {
            case 40 -> "SHA-1";
            case 64 -> "SHA-256";
            case 128 -> "SHA-512";
            default -> throw new IllegalArgumentException("Nobody knows what checksum " + checksum + " is");
        });
        this.progress = progress;
    }

    public static MessageDigest digest(String algorithm) {
        try {
            return MessageDigest.getInstance(algorithm);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        int read = super.read(buffer, offset, length);
        if (read > 0) {
            digest.update(buffer, offset, read);
            progress.accept(read);
        } else if (read < 0 && !ended) {
            ended = true;
            String received = HexFormat.of().formatHex(digest.digest());
            if (!received.equalsIgnoreCase(checksum)) {
                throw new IOException("The download has the checksum " + received + " and not " + checksum);
            }
        }
        return read;
    }

    /** What was skipped would be missing in the checksum. */
    @Override
    public long skip(long bytes) throws IOException {
        return readNBytes((int) Math.min(bytes, 1 << 16)).length;
    }

    @Override
    public boolean markSupported() {
        return false;
    }
}
