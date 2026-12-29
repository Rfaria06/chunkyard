package chunkyard.standin;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Behaves like a Minecraft 26.4 server as far as Chunkyard can tell, and also does on command what players would do. */
public final class StandInServer {

    private static final int PORT = 25565;
    /** All that there is in its world. */
    private static final Path BUILDINGS = Path.of("world", "buildings.txt");

    private final Set<String> players = new TreeSet<>();
    private final List<ByteBuffer> leak = new ArrayList<>();

    private StandInServer() {
    }

    public static void main(String... args) throws IOException {
        Files.createDirectories(Path.of("logs"));
        Files.createDirectories(BUILDINGS.getParent());
        if (!Files.exists(BUILDINGS)) {
            Files.writeString(BUILDINGS, "a tree");
        }
        try (ServerSocket _ = new ServerSocket(PORT)) {
            Runtime.getRuntime().addShutdownHook(new Thread(StandInServer::save));
            print("INFO", "Starting minecraft server version stand-in");
            print("INFO", "Done (0.123s)! For help, type \"help\"");
            new StandInServer().obey(new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)));
        }
    }

    private void obey(BufferedReader console) throws IOException {
        for (String line = console.readLine(); line != null; line = console.readLine()) {
            String[] words = line.split(" ", 2);
            String rest = words.length > 1 ? words[1] : "";
            switch (words[0]) {
                case "list" -> chat("There are " + players.size() + " of a max of 20 players online: "
                        + String.join(", ", players));
                case "say" -> print("INFO", "[Not Secure] [Server] " + rest);
                case "stop" -> {
                    print("INFO", "Stopping the server");
                    return;
                }
                case "join" -> {
                    players.add(rest);
                    chat(rest + " joined the game");
                }
                case "leave" -> {
                    players.remove(rest);
                    chat(rest + " left the game");
                }
                case "lag" -> print("WARN", "Can't keep up! Is the server overloaded? Running 2034ms or 40 ticks behind");
                case "look" -> look();
                case "save-off" -> chat("Automatic saving is now disabled");
                case "save-on" -> chat("Automatic saving is now enabled");
                case "save-all" -> {
                    chat("Saving the game (this may take a moment!)");
                    chat("Saved the game");
                }
                case "build" -> {
                    Files.writeString(BUILDINGS, Files.readString(BUILDINGS) + ", " + rest);
                    chat("Built " + rest);
                }
                case "buildings" -> chat("Here stands " + Files.readString(BUILDINGS));
                case "crash" -> {
                    print("ERROR", "Encountered an unexpected exception");
                    Runtime.getRuntime().halt(1);
                }
                case "leak" -> leak();
                default -> chat("Unknown or incomplete command. See below for error");
            }
        }
    }

    private static void look() throws IOException {
        try (var files = Files.list(Path.of("."))) {
            print("INFO", "Files here: " + String.join(" ", files.map(file -> file.getFileName().toString()).sorted().toList()));
        }
        print("INFO", "User id: " + Files.getAttribute(Path.of("/proc/self"), "unix:uid"));
    }

    private void leak() {
        while (true) {
            ByteBuffer part = ByteBuffer.allocateDirect(16 << 20);
            while (part.hasRemaining()) {
                part.putLong(1);
            }
            leak.add(part);
        }
    }

    private static void save() {
        try {
            Files.writeString(Path.of("saved"), "yes");
        } catch (IOException e) {
            print("ERROR", e.toString());
        }
        print("INFO", "ThreadedAnvilChunkStorage: All dimensions are saved");
    }

    private static void chat(String text) {
        print("INFO", "System chat: " + text);
    }

    private static synchronized void print(String level, String text) {
        System.out.println("[" + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + "] [Server thread/"
                + level + "]: " + text);
    }
}
