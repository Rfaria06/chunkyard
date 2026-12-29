package chunkyard.core.server;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import chunkyard.core.server.LogLine.Kind;

/** Understands what a Minecraft server prints. Apart from what stands in front, it is the same since Minecraft 1.12. */
final class LogReader {

    /** Since 26.4, everything the game itself says in the chat is marked, and chat without a signature since 1.19. */
    private static final Pattern LINE = Pattern.compile(
            "\\[[^\\]]*\\] \\[[^\\]]*/([A-Z]+)\\]: (?:System chat: |\\[Not Secure\\] )?(.*)");
    private static final Pattern ONLINE = Pattern.compile("Done \\([\\d.,]+s\\)! For help, .*");
    private static final Pattern JOINED = Pattern.compile("(\\w{1,16})(?: \\(formerly known as \\w+\\))? joined the game");
    private static final Pattern LEFT = Pattern.compile("(\\w{1,16}) left the game");
    /** The answer to the command "list", which Chunkyard asks after it was away. */
    private static final Pattern PLAYER_LIST = Pattern.compile("There are \\d+.* players online:(.*)");
    /** Minecraft 1.12 says "world". */
    private static final Pattern SAVED = Pattern.compile("Saved the (?:game|world)");
    private static final Pattern CHAT = Pattern.compile("(?:<\\w+>|\\[[^\\]]+\\]|\\*) .*");
    private static final Pattern ADVANCEMENT = Pattern.compile(
            "\\w{1,16} has (?:made the advancement|completed the challenge|reached the goal) \\[.*\\]");
    private static final Pattern CRASHED = Pattern.compile(
            "(?:This crash report has been saved to|Encountered an unexpected exception|Failed to start the minecraft server).*");

    /** What a server says about {@link chunkyard.core.server.port.ServerControl}, which would only confuse people. */
    private static final Pattern ABOUT_CHUNKYARD = Pattern.compile("RPC Connection #\\d+: .*");

    private LogReader() {
    }

    static LogLine read(Instant at, String printed) {
        Matcher line = LINE.matcher(printed);
        if (!line.matches()) {
            // The lines of a stack trace, and whatever Java itself has to say.
            return new LogLine(at, Kind.NORMAL, printed);
        }
        String text = line.group(2);
        return new LogLine(at, switch (line.group(1)) {
            case "ERROR", "FATAL" -> Kind.ERROR;
            case "WARN" -> Kind.WARNING;
            default -> kindOf(text);
        }, text);
    }

    private static Kind kindOf(String text) {
        if (CHAT.matcher(text).matches()) {
            return Kind.CHAT;
        }
        if (JOINED.matcher(text).matches()) {
            return Kind.JOINED;
        }
        return ADVANCEMENT.matcher(text).matches() ? Kind.ADVANCEMENT : Kind.NORMAL;
    }

    static boolean isOnline(LogLine line) {
        return line.kind() == Kind.NORMAL
                && (ONLINE.matcher(line.text()).matches() || PLAYER_LIST.matcher(line.text()).matches());
    }

    static List<String> whoIsListed(LogLine line) {
        return line.kind() == Kind.NORMAL
                ? firstGroup(PLAYER_LIST, line).stream()
                        .flatMap(names -> Stream.of(names.split(",")))
                        .map(String::strip)
                        .filter(name -> !name.isEmpty())
                        .toList()
                : List.of();
    }

    static Optional<String> whoJoined(LogLine line) {
        return line.kind() == Kind.JOINED ? firstGroup(JOINED, line) : Optional.empty();
    }

    static Optional<String> whoLeft(LogLine line) {
        return line.kind() == Kind.NORMAL ? firstGroup(LEFT, line) : Optional.empty();
    }

    static boolean isAboutChunkyard(LogLine line) {
        return line.kind() == Kind.NORMAL && ABOUT_CHUNKYARD.matcher(line.text()).matches();
    }

    static boolean isSaved(LogLine line) {
        return line.kind() == Kind.NORMAL && SAVED.matcher(line.text()).matches();
    }

    static boolean isCrash(LogLine line) {
        return line.kind() == Kind.ERROR && CRASHED.matcher(line.text()).matches();
    }

    static boolean isOutOfMemory(LogLine line) {
        return line.kind() != Kind.CHAT && line.text().contains("java.lang.OutOfMemoryError");
    }

    private static Optional<String> firstGroup(Pattern pattern, LogLine line) {
        Matcher matcher = pattern.matcher(line.text());
        return matcher.matches() ? Optional.of(matcher.group(1)) : Optional.empty();
    }
}
