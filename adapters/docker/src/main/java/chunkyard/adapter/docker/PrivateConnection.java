package chunkyard.adapter.docker;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.StreamType;

import chunkyard.core.server.port.ServerRuntime.Connection;

/**
 * Reaches a port that is only open inside the server's container. A small program in there passes everything on, so the
 * port never has to be open to anybody else, and it does not matter where Chunkyard itself runs.
 */
final class PrivateConnection extends ResultCallback.Adapter<Frame> implements Connection {

    private static final Duration PATIENCE = Duration.ofSeconds(10);
    private static final Duration LAST_WORDS = Duration.ofSeconds(1);
    /** Ends as soon as either side does. The shell opens the connection by itself, so the image needs no other tool. */
    private static final String PASS_ON =
            "exec 3<>/dev/tcp/localhost/$1 || exit; cat <&3 & cat <&0 >&3 & wait -n; kill $(jobs -p)";

    private final Pipe toServer = new Pipe(Duration.ofDays(1));
    private final Pipe fromServer = new Pipe(PATIENCE);
    private final CountDownLatch over = new CountDownLatch(1);

    static String[] command(int port) {
        return new String[] {"bash", "-c", PASS_ON, "bash", String.valueOf(port)};
    }

    /** What Docker sends into the container. */
    InputStream typed() {
        return toServer.end();
    }

    @Override
    public InputStream in() {
        return fromServer.end();
    }

    @Override
    public OutputStream out() {
        return toServer;
    }

    @Override
    public void onNext(Frame frame) {
        if (frame.getStreamType() == StreamType.STDOUT || frame.getStreamType() == StreamType.RAW) {
            fromServer.put(frame.getPayload());
        }
    }

    @Override
    public void onError(Throwable problem) {
        fromServer.close();
        over.countDown();
        super.onError(problem);
    }

    @Override
    public void onComplete() {
        fromServer.close();
        over.countDown();
        super.onComplete();
    }

    @Override
    public void close() {
        toServer.close();
        try {
            // The program in the container ends now, and Docker should hear that before it is hung up on.
            over.await(LAST_WORDS.toMillis(), TimeUnit.MILLISECONDS);
            super.close();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            // Everything that was worth hearing has been heard.
        }
    }

    /** What is written into it can be read at its end, on another thread. */
    private static final class Pipe extends OutputStream {

        private static final byte[] LAST = new byte[0];

        private final BlockingQueue<byte[]> parts = new LinkedBlockingQueue<>();
        private final Duration patience;

        Pipe(Duration patience) {
            this.patience = patience;
        }

        void put(byte[] part) {
            if (part.length > 0) {
                parts.add(part);
            }
        }

        @Override
        public void write(int one) {
            parts.add(new byte[] {(byte) one});
        }

        @Override
        public void write(byte[] bytes, int offset, int length) {
            put(Arrays.copyOfRange(bytes, offset, offset + length));
        }

        @Override
        public void close() {
            parts.add(LAST);
        }

        InputStream end() {
            return new InputStream() {

                private ByteArrayInputStream part = new ByteArrayInputStream(LAST);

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
                    if (part.available() == 0) {
                        byte[] next = next();
                        if (next == LAST) {
                            // For whoever asks again.
                            parts.add(LAST);
                            return -1;
                        }
                        part = new ByteArrayInputStream(next);
                    }
                    return part.read(buffer, offset, length);
                }
            };
        }

        private byte[] next() throws IOException {
            try {
                byte[] next = parts.poll(patience.toSeconds(), TimeUnit.SECONDS);
                if (next == null) {
                    throw new IOException("Nothing arrived for " + patience.toSeconds() + " seconds");
                }
                return next;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException();
            }
        }
    }
}
