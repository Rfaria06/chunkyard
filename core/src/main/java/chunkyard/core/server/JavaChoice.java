package chunkyard.core.server;

import java.util.List;
import java.util.stream.Stream;

/** Which Java a server runs on, and what it is told when it starts. */
final class JavaChoice {

    /** The versions that keep getting security fixes. Minecraft also asks for others, such as 16. */
    private static final List<Integer> MAINTAINED = List.of(8, 17, 21, 25);

    private static final String LOGGING = "log4j2-before-1.17.xml";

    private JavaChoice() {
    }

    static int atLeast(int needed) {
        return MAINTAINED.stream().filter(version -> version >= needed).findFirst().orElse(needed);
    }

    static boolean needsOwnLogging(Server server) {
        return server.java() == 8;
    }

    static String loggingFile() {
        return LOGGING;
    }

    /**
     * @param more    what the software of the server asks for
     * @param program what has to run
     */
    static List<String> arguments(Server server, List<String> more, List<String> program) {
        return Stream.of(
                Stream.of("-Xmx" + heap(server.memory()) + "M"),
                chatCannotRunCode(server),
                more.stream(),
                program.stream(),
                Stream.of("nogui")).flatMap(part -> part).toList();
    }

    /** Java needs memory besides the game's own, and the server is ended if both together use too much. */
    private static int heap(int memory) {
        return memory - Math.clamp(memory / 4, 512, 1536);
    }

    /** CVE-2021-44228. Mojang never fixed the servers before 1.18.1 and asks everyone to start them like this. */
    private static Stream<String> chatCannotRunCode(Server server) {
        if (needsOwnLogging(server)) {
            return Stream.of("-Dlog4j.configurationFile=" + LOGGING);
        }
        return server.version().equals("1.18") || server.version().equals("1.17") || server.version().startsWith("1.17.")
                ? Stream.of("-Dlog4j2.formatMsgNoLookups=true")
                : Stream.empty();
    }
}
