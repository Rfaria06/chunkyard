package chunkyard.adapter.docker;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Knows when it has arrived: the library sends what it has read before it asks for more. */
final class TypedLine extends ByteArrayInputStream {

    private final CountDownLatch sent = new CountDownLatch(1);

    TypedLine(String line) {
        super((line + "\n").getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public synchronized int read(byte[] buffer, int offset, int length) {
        int read = super.read(buffer, offset, length);
        if (read < 0) {
            sent.countDown();
        }
        return read;
    }

    boolean awaitSent() throws InterruptedException {
        return sent.await(10, TimeUnit.SECONDS);
    }
}
