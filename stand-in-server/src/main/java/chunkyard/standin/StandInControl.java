package chunkyard.standin;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The little of Minecraft's server management protocol that Chunkyard uses. */
final class StandInControl {

    private static final Pattern SETTING = Pattern.compile("minecraft:serversettings/(\\w+)/set");
    private static final Pattern PARAMS = Pattern.compile("\"params\":\\[(.*?)]");
    private static final Pattern ID = Pattern.compile("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    private static final Pattern NAME = Pattern.compile("\"name\":\"(\\w+)\"");
    private static final Pattern LEVEL = Pattern.compile("\"permissionLevel\":(\\d)");

    private StandInControl() {
    }

    /** Only programs on the same computer get here, as with Minecraft and the settings that Chunkyard gives it. */
    static void listen(int port, String secret) throws IOException {
        ServerSocket server = new ServerSocket(port, 5, InetAddress.getLoopbackAddress());
        Thread.ofVirtual().start(() -> {
            while (true) {
                try (Socket program = server.accept()) {
                    answer(program, secret);
                } catch (IOException e) {
                    StandInServer.print("INFO", "RPC Connection #1: " + e.getMessage());
                }
            }
        });
    }

    private static void answer(Socket program, String secret) throws IOException {
        DataInputStream in = new DataInputStream(program.getInputStream());
        StringBuilder head = new StringBuilder();
        while (!head.toString().endsWith("\r\n\r\n")) {
            head.append((char) in.readUnsignedByte());
        }
        if (!head.toString().contains("Authorization: Bearer " + secret + "\r\n")) {
            program.getOutputStream().write("HTTP/1.1 401 Unauthorized\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            return;
        }
        program.getOutputStream().write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n\r\n"
                .getBytes(StandardCharsets.US_ASCII));
        String request = read(in);
        send(program.getOutputStream(), "{\"jsonrpc\":\"2.0\",\"method\":\"minecraft:notification/something\"}");
        boolean known = obey(request);
        send(program.getOutputStream(), known ? "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":true}"
                : "{\"jsonrpc\":\"2.0\",\"id\":1,\"error\":{\"code\":-32601,\"message\":\"Method not found\"}}");
        // The program says goodbye.
        in.readUnsignedByte();
    }

    private static boolean obey(String request) throws IOException {
        Matcher setting = SETTING.matcher(request);
        if (setting.find()) {
            Matcher value = PARAMS.matcher(request);
            if (value.find()) {
                // The last line with a name counts. Minecraft writes the whole file anew, and has other names for some.
                Files.writeString(Path.of("server.properties"), "\n" + setting.group(1).replace('_', '-') + "="
                        + value.group(1).replace("\"", ""), StandardOpenOption.APPEND);
            }
            return true;
        }
        if (request.contains("minecraft:operators/remove")) {
            Files.writeString(Path.of("ops.json"), "[]");
            return true;
        }
        Matcher id = ID.matcher(request);
        Matcher name = NAME.matcher(request);
        Matcher level = LEVEL.matcher(request);
        if (request.contains("minecraft:operators/add") && id.find() && name.find() && level.find()) {
            Files.writeString(Path.of("ops.json"), "[{\"uuid\": \"" + id.group() + "\", \"name\": \"" + name.group(1)
                    + "\", \"level\": " + level.group(1) + ", \"bypassesPlayerLimit\": false}]");
            return true;
        }
        return false;
    }

    private static String read(DataInputStream in) throws IOException {
        in.readUnsignedByte();
        int length = in.readUnsignedByte() & 0x7f;
        if (length == 126) {
            length = in.readUnsignedShort();
        }
        byte[] mask = in.readNBytes(4);
        byte[] text = in.readNBytes(length);
        for (int i = 0; i < length; i++) {
            text[i] ^= mask[i % 4];
        }
        return new String(text, StandardCharsets.UTF_8);
    }

    /** Long messages have another form, but there are none here. */
    private static void send(OutputStream out, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        out.write(0x81);
        out.write(bytes.length);
        out.write(bytes);
        out.flush();
    }
}
