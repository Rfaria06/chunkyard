package chunkyard.adapter.minecraft;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerControl.Access;
import chunkyard.core.server.port.ServerRuntime;
import chunkyard.core.server.port.ServerRuntime.Connection;
import tools.jackson.databind.ObjectMapper;

class ManagementProtocolTest {

    private static final String WELCOME = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n\r\n";
    private static final String DONE = "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":true}";

    private final Access server = new Access(new ServerId(UUID.randomUUID()), "secret");
    private final ByteArrayOutputStream sent = new ByteArrayOutputStream();
    private final ByteArrayOutputStream answer = new ByteArrayOutputStream();
    private final ManagementProtocol protocol = new ManagementProtocol((ServerRuntime) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {ServerRuntime.class}, (_, _, _) -> new Scripted()),
            new ObjectMapper());

    @Test
    void changesASettingAndWaitsForTheAnswer() throws IOException {
        answer.write(WELCOME.getBytes(StandardCharsets.US_ASCII));
        frame(0x89, "still there?");
        // It tells everybody about the change, in two parts and longer than a short message can be.
        frame(0x01, "{\"jsonrpc\":\"2.0\",\"method\":\"minecraft:notification/" + "x".repeat(200));
        frame(0x80, "\"}");
        frame(0x81, DONE);

        protocol.change(server, "motd", "Grüße ".repeat(30));

        DataInputStream in = new DataInputStream(new ByteArrayInputStream(sent.toByteArray()));
        assertThat(readHead(in)).startsWith("GET / HTTP/1.1\r\n").contains("\r\nAuthorization: Bearer secret\r\n");
        assertThat(readFrame(in)).contains("\"method\":\"minecraft:serversettings/motd/set\"",
                "\"params\":[\"" + "Grüße ".repeat(30) + "\"]");
        assertThat(readFrame(in)).isEqualTo("still there?");
    }

    @Test
    void namesAModerator() throws IOException {
        answer.write(WELCOME.getBytes(StandardCharsets.US_ASCII));
        frame(0x81, DONE);

        protocol.makeOperator(server, new UUID(0, 1), "mika", 3);

        DataInputStream in = new DataInputStream(new ByteArrayInputStream(sent.toByteArray()));
        readHead(in);
        assertThat(readFrame(in)).contains("minecraft:operators/add", "\"permissionLevel\":3",
                "\"id\":\"00000000-0000-0000-0000-000000000001\"", "\"name\":\"mika\"");
    }

    @Test
    void saysSoWhenTheServerDoesNotDoIt() throws IOException {
        answer.write("HTTP/1.1 401 Unauthorized\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        assertRefused();

        answer.reset();
        answer.write(WELCOME.getBytes(StandardCharsets.US_ASCII));
        frame(0x81, "{\"jsonrpc\":\"2.0\",\"id\":1,\"error\":{\"code\":-32601}}");
        assertRefused();

        answer.reset();
        answer.write(WELCOME.getBytes(StandardCharsets.US_ASCII));
        assertRefused();
    }

    private void assertRefused() {
        assertThatExceptionOfType(ChunkyardException.class)
                .isThrownBy(() -> protocol.change(server, "view_distance", 12))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.SERVER_NOT_ANSWERING);
    }

    private void frame(int first, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        DataOutputStream out = new DataOutputStream(answer);
        out.writeByte(first);
        if (bytes.length < 126) {
            out.writeByte(bytes.length);
        } else {
            out.writeByte(126);
            out.writeShort(bytes.length);
        }
        out.write(bytes);
    }

    private static String readHead(DataInputStream in) throws IOException {
        StringBuilder head = new StringBuilder();
        while (!head.toString().endsWith("\r\n\r\n")) {
            head.append((char) in.readUnsignedByte());
        }
        return head.toString();
    }

    private static String readFrame(DataInputStream in) throws IOException {
        in.readUnsignedByte();
        int length = in.readUnsignedByte() & 0x7f;
        length = length == 126 ? in.readUnsignedShort() : length;
        byte[] mask = in.readNBytes(4);
        byte[] content = in.readNBytes(length);
        for (int i = 0; i < length; i++) {
            content[i] ^= mask[i % 4];
        }
        return new String(content, StandardCharsets.UTF_8);
    }

    private final class Scripted implements Connection {

        @Override
        public InputStream in() {
            return new ByteArrayInputStream(answer.toByteArray());
        }

        @Override
        public OutputStream out() {
            return sent;
        }

        @Override
        public void close() {
        }
    }
}
