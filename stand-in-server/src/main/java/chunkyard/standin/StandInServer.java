package chunkyard.standin;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.ServerSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/** Behaves like a Minecraft 26.4 server as far as Chunkyard can tell, and also does on command what players would do. */
public final class StandInServer {

    private static final int PORT = 25565;

    /** All that there is in its world. */
    private final Path buildings;
    private final Map<String, String> rules = new TreeMap<>(Map.of("keep_inventory", "false",
            "fire_spread_radius_around_player", "128", "players_sleeping_percentage", "100"));
    private final Set<String> players = new TreeSet<>();
    private final List<ByteBuffer> leak = new ArrayList<>();
    private final long started = System.nanoTime();
    /** 0 as long as it keeps up. */
    private long strugglingSince;

    private StandInServer(Path world) throws IOException {
        this.buildings = world.resolve("buildings.txt");
        Files.createDirectories(Path.of("logs"));
        Files.createDirectories(world);
        if (!Files.exists(buildings)) {
            Files.writeString(buildings, "a tree");
            // By this file, everybody knows that the folder is a world.
            Files.writeString(world.resolve("level.dat"), "not a real one");
        }
    }

    public static void main(String... args) throws IOException {
        if (args.length == 2 && args[0].equals("install")) {
            install(Path.of(args[1]));
            return;
        }
        // Minecraft runs its game in one thread as well, and Chunkyard looks how busy that is.
        new Thread(() -> {
            try {
                run();
            } catch (Throwable e) {
                // Otherwise Java would end as if nothing had happened, because this is not its main thread.
                e.printStackTrace();
                Runtime.getRuntime().halt(1);
            }
        }, "Server thread").start();
    }

    private static void run() throws IOException {
        Properties settings = new Properties();
        try (Reader file = Files.newBufferedReader(Path.of("server.properties"))) {
            settings.load(file);
        } catch (IOException e) {
            print("WARN", "Without settings, it uses its own");
        }
        loadMods();
        StandInServer server = new StandInServer(Path.of(settings.getProperty("level-name", "world")));
        try (ServerSocket _ = new ServerSocket(PORT)) {
            Runtime.getRuntime().addShutdownHook(new Thread(StandInServer::save));
            print("INFO", "Starting minecraft server version stand-in");
            if (settings.containsKey("management-server-port")) {
                StandInControl.listen(Integer.parseInt(settings.getProperty("management-server-port")),
                        settings.getProperty("management-server-secret"));
            }
            print("INFO", "Done (0.123s)! For help, type \"help\"");
            server.obey(new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)));
        }
    }

    /** Does what the installer of NeoForge does, only that nothing has to be changed. */
    private static void install(Path target) throws IOException {
        System.out.println("Step one");
        Files.createDirectories(target.getParent());
        Files.copy(Path.of("installer.jar"), target, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Says what Fabric says if one of them cannot be loaded. */
    private static void loadMods() throws IOException {
        if (!Files.isDirectory(Path.of("mods"))) {
            return;
        }
        List<String> mods;
        try (var files = Files.list(Path.of("mods"))) {
            mods = files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".jar")).sorted().toList();
        }
        if (mods.stream().anyMatch(name -> name.startsWith("broken"))) {
            print("ERROR", "Incompatible mods found!");
            System.out.println("""
                    net.fabricmc.loader.impl.FormattedException: Some of your mods are incompatible with the game!
                    More details:
                    \t - Mod 'Broken' (broken) 1.1 requires any version of glue, which is missing!""");
            Runtime.getRuntime().halt(1);
        }
        print("INFO", "Loading " + mods.size() + " mods: " + String.join(" ", mods));
    }

    private void obey(BufferedReader console) throws IOException {
        for (String line = console.readLine(); line != null; line = next(console)) {
            // On a server for plugins, Chunkyard says whose command it means.
            String[] words = line.replaceFirst("^minecraft:", "").split(" ", 2);
            String rest = words.length > 1 ? words[1] : "";
            switch (words[0]) {
                case "list" -> chat("There are " + players.size() + " of a max of 20 players online: "
                        + String.join(", ", players));
                case "say" -> print("INFO", "[Not Secure] [Server] " + rest);
                case "stop" -> {
                    print("INFO", "Stopping the server");
                    return;
                }
                case "join" -> join(rest);
                case "leave" -> leave(rest);
                case "whitelist" -> whitelist(rest);
                case "ban" -> ban(rest.split(" ", 2));
                case "pardon" -> {
                    Files.writeString(Path.of("banned-players.json"), "[]");
                    chat("Unbanned " + rest);
                }
                case "kick" -> leave(rest.split(" ")[0]);
                case "gamerule" -> gamerule(rest.split(" "));
                case "execute" -> gamerule(rest.replaceFirst(".* gamerule ", "").split(" "));
                case "lag" -> print("WARN", "Can't keep up! Is the server overloaded? Running 2034ms or 40 ticks behind");
                case "pause" -> print("INFO", "Server empty for 60 seconds, pausing");
                case "struggle" -> struggle();
                case "time" -> chat("The game time is " + time() + " tick(s)");
                case "look" -> look();
                case "save-off" -> chat("Automatic saving is now disabled");
                case "save-on" -> chat("Automatic saving is now enabled");
                case "save-all" -> {
                    chat("Saving the game (this may take a moment!)");
                    chat("Saved the game");
                }
                case "build" -> {
                    Files.writeString(buildings, Files.readString(buildings) + ", " + rest);
                    chat("Built " + rest);
                }
                case "buildings" -> chat("Here stands " + Files.readString(buildings));
                case "crash" -> {
                    print("ERROR", "Encountered an unexpected exception");
                    Runtime.getRuntime().halt(1);
                }
                case "leak" -> leak();
                default -> chat("Unknown or incomplete command. See below for error");
            }
        }
    }

    /** While it struggles, it is busy all the time. */
    private String next(BufferedReader console) throws IOException {
        while (strugglingSince != 0 && !console.ready()) {
            Thread.onSpinWait();
        }
        return console.readLine();
    }

    /** From now on, time in its world only goes by half as fast as it should. */
    private void struggle() {
        print("WARN", "Can't keep up! Is the server overloaded? Running 2034ms or 40 ticks behind");
        strugglingSince = System.nanoTime();
    }

    private long time() {
        long now = System.nanoTime();
        return (now - started - (strugglingSince == 0 ? 0 : (now - strugglingSince) / 2)) / 50_000_000;
    }

    private void join(String name) throws IOException {
        Files.writeString(Path.of("usercache.json"), "[" + entry(name) + "}]");
        players.add(name);
        chat(name + " joined the game");
    }

    private void leave(String name) {
        if (players.remove(name)) {
            chat(name + " left the game");
        }
    }

    /** Whoever is not on the list has to leave, as Chunkyard tells every server to enforce it. */
    private void whitelist(String what) throws IOException {
        Path file = Path.of("whitelist.json");
        String allowed = Files.exists(file) ? Files.readString(file) : "";
        if (what.equals("reload")) {
            chat("Reloaded the whitelist");
            List.copyOf(players).stream().filter(name -> !allowed.contains(idOf(name))).forEach(this::leave);
        } else {
            int count = allowed.split("\"uuid\"", -1).length - 1;
            chat(count == 0 ? "There are no whitelisted players" : "There are " + count + " whitelisted player(s): ...");
        }
    }

    private void ban(String... nameAndReason) throws IOException {
        Files.writeString(Path.of("banned-players.json"), "[" + entry(nameAndReason[0])
                + ", \"created\": \"2026-12-29 12:00:00 +0000\", \"source\": \"Server\", \"expires\": \"forever\", \"reason\": \""
                + (nameAndReason.length > 1 ? nameAndReason[1] : "Banned by an operator.") + "\"}]");
        chat("Banned " + nameAndReason[0]);
        leave(nameAndReason[0]);
    }

    private void gamerule(String... nameAndValue) {
        String name = nameAndValue[0];
        if (nameAndValue.length > 1) {
            rules.put(name, nameAndValue[1]);
            chat("Game rule " + name + " is now set to " + nameAndValue[1]);
        } else {
            chat("Game rule " + name + " is currently set to " + rules.getOrDefault(name, "true"));
        }
    }

    /** The tests look people up in the same way. */
    private static String idOf(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static String entry(String name) {
        return "{\"uuid\": \"" + idOf(name) + "\", \"name\": \"" + name + "\"";
    }

    private static void look() throws IOException {
        try (var files = Files.list(Path.of("."))) {
            print("INFO", "Files here: " + String.join(" ", files.map(file -> file.getFileName().toString()).sorted().toList()));
        }
        print("INFO", "User id: " + Files.getAttribute(Path.of("/proc/self"), "unix:uid"));
    }

    private void leak() {
        while (true) {
            try {
                ByteBuffer part = ByteBuffer.allocateDirect(1 << 20);
                while (part.hasRemaining()) {
                    part.putLong(1);
                }
                leak.add(part);
            } catch (OutOfMemoryError e) {
                // Linux can refuse before it ends the program, which is what this is for.
            }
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

    static synchronized void print(String level, String text) {
        System.out.println("[" + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + "] [Server thread/"
                + level + "]: " + text);
    }
}
