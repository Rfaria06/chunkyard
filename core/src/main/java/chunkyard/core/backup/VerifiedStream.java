package chunkyard.core.backup;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.IntConsumer;

/**
 * Ends after the expected size and fails right before that if what came out is not the expected content. So whoever
 * reads it to the end has the right content, and whoever stores it never stores anything else.
 */
final class VerifiedStream extends FilterInputStream {

    private final String content;
    private final MessageDigest digest = sha256();
    private final IntConsumer progress;
    private long left;
    private boolean verified;
    private boolean wrong;
    private boolean unreadable;

    /** @param progress hears how many bytes were read each time */
    VerifiedStream(InputStream in, String content, long size, IntConsumer progress) {
        super(in);
        this.content = content;
        this.left = size;
        this.progress = progress;
    }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String name(MessageDigest digest) {
        return HexFormat.of().formatHex(digest.digest());
    }

    /** Whether it could be read and was something else. */
    boolean isWrong() {
        return wrong;
    }

    boolean isUnreadable() {
        return unreadable;
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        if (left == 0) {
            verify();
            return -1;
        }
        int read;
        try {
            read = super.read(buffer, offset, (int) Math.min(length, left));
        } catch (IOException e) {
            unreadable = true;
            throw e;
        }
        if (read < 0) {
            throw wrong("It ends " + left + " bytes too early");
        }
        digest.update(buffer, offset, read);
        left -= read;
        if (left == 0) {
            verify();
        }
        progress.accept(read);
        return read;
    }

    @Override
    public long skip(long count) throws IOException {
        return count <= 0 || read(new byte[(int) Math.min(count, 8192)]) < 0 ? 0 : Math.min(count, 8192);
    }

    @Override
    public int available() throws IOException {
        return (int) Math.min(left, super.available());
    }

    @Override
    public boolean markSupported() {
        return false;
    }

    private void verify() throws IOException {
        if (!verified) {
            verified = true;
            String found = name(digest);
            if (!found.equals(content)) {
                throw wrong("Its content is " + found);
            }
        }
    }

    private IOException wrong(String why) {
        wrong = true;
        return new IOException("This is not the content " + content + ". " + why);
    }
}
