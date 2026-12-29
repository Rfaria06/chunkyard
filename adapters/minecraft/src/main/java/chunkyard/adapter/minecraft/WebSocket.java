package chunkyard.adapter.minecraft;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

import chunkyard.core.server.port.ServerRuntime.Connection;

/**
 * The part of the WebSocket protocol (RFC 6455) that a short talk with a Minecraft server needs. The JDK has a client,
 * but it insists on opening the connection itself, and only the runtime can reach the server.
 */
final class WebSocket implements AutoCloseable {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MOST = 16 << 20;

    private static final int LAST_PART = 0x80;
    private static final int MASKED = 0x80;
    private static final int TEXT = 1;
    private static final int CLOSE = 8;
    private static final int PING = 9;
    private static final int PONG = 10;

    private final DataInputStream in;
    private final DataOutputStream out;

    private WebSocket(Connection connection) {
        this.in = new DataInputStream(connection.in());
        this.out = new DataOutputStream(connection.out());
    }

    static WebSocket open(Connection connection, String secret) throws IOException {
        WebSocket socket = new WebSocket(connection);
        socket.out.write(String.join("\r\n",
                "GET / HTTP/1.1",
                "Host: localhost",
                "Connection: Upgrade",
                "Upgrade: websocket",
                "Sec-WebSocket-Version: 13",
                "Sec-WebSocket-Key: " + Base64.getEncoder().encodeToString(random(16)),
                "Authorization: Bearer " + secret,
                "", "").getBytes(StandardCharsets.US_ASCII));
        socket.out.flush();
        String answer = socket.readHead();
        if (!answer.startsWith("HTTP/1.1 101 ")) {
            throw new IOException("The server does not let Chunkyard in: " + answer.lines().findFirst().orElse(""));
        }
        return socket;
    }

    private String readHead() throws IOException {
        StringBuilder head = new StringBuilder();
        while (!head.toString().endsWith("\r\n\r\n")) {
            if (head.length() > 1 << 14) {
                throw new IOException("This is no answer to a WebSocket");
            }
            head.append((char) in.readUnsignedByte());
        }
        return head.toString();
    }

    void send(String text) throws IOException {
        send(TEXT, text.getBytes(StandardCharsets.UTF_8));
    }

    /** Waits for the next message. */
    String receive() throws IOException {
        ByteArrayOutputStream message = new ByteArrayOutputStream();
        while (true) {
            int first = in.readUnsignedByte();
            int length = readLength(in.readUnsignedByte());
            byte[] content = in.readNBytes(length);
            if (content.length < length) {
                throw new IOException("The connection broke in the middle of a message");
            }
            switch (first & 0xf) {
                case PING -> send(PONG, content);
                case PONG -> {
                    // Nobody asked for it, but that is allowed.
                }
                case CLOSE -> throw new IOException("The server ended the connection");
                default -> {
                    message.write(content);
                    if ((first & LAST_PART) != 0) {
                        return message.toString(StandardCharsets.UTF_8);
                    }
                }
            }
        }
    }

    private int readLength(int second) throws IOException {
        long length = switch (second) {
            case 126 -> in.readUnsignedShort();
            case 127 -> in.readLong();
            default -> second;
        };
        if (length < 0 || length > MOST) {
            throw new IOException("A message is too long");
        }
        return (int) length;
    }

    /** Whoever opens a connection has to mix everything with random numbers, which confuses old proxies less. */
    private void send(int kind, byte[] content) throws IOException {
        out.writeByte(LAST_PART | kind);
        if (content.length < 126) {
            out.writeByte(MASKED | content.length);
        } else if (content.length <= 0xffff) {
            out.writeByte(MASKED | 126);
            out.writeShort(content.length);
        } else {
            out.writeByte(MASKED | 127);
            out.writeLong(content.length);
        }
        byte[] mask = random(4);
        out.write(mask);
        byte[] mixed = new byte[content.length];
        for (int i = 0; i < content.length; i++) {
            mixed[i] = (byte) (content[i] ^ mask[i % 4]);
        }
        out.write(mixed);
        out.flush();
    }

    private static byte[] random(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    @Override
    public void close() throws IOException {
        send(CLOSE, new byte[0]);
    }
}
