package chunkyard.core.server;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import chunkyard.core.server.LogLine.Kind;

/** Understands what a Minecraft server prints. Apart from what stands in front, it is the same since Minecraft 1.12. */
final class LogReader {

    /**
     * Since 26.4, everything the game itself says in the chat is marked, and chat without a signature since 1.19. Forge and
     * NeoForge add which part of the server it comes from.
     */
    private static final Pattern LINE = Pattern.compile(
            "\\[[^\\]]*\\] \\[[^\\]]*/([A-Z]+)\\](?: \\[[^\\]]*\\])?: (?:System chat: |\\[Not Secure\\] )?(.*)");
    /** Paper leaves out the thread, and puts the name of a plugin where others have the name of who is talking. */
    private static final Pattern PAPER_LINE = Pattern.compile(
            "\\[\\d\\d:\\d\\d:\\d\\d ([A-Z]+)\\]: (?:System chat: |(\\[Not Secure\\]) )?(.*)");
    private static final Pattern PLUGIN = Pattern.compile("\\[(?!Server\\])[^\\]]+\\] .*");
    private static final Pattern ONLINE = Pattern.compile("Done \\([\\d.,]+s\\)! For help, .*");
    private static final Pattern JOINED = Pattern.compile("(\\w{1,16})(?: \\(formerly known as \\w+\\))? joined the game");
    private static final Pattern LEFT = Pattern.compile("(\\w{1,16}) left the game");
    /** A plugin can give people other words when they come and go, but never these. */
    private static final Pattern LOGGED_IN = Pattern.compile("(\\w{1,16})\\[[^\\]]*\\] logged in with entity id .*");
    private static final Pattern DISCONNECTED = Pattern.compile("(\\w{1,16}) lost connection: .*");
    /** The answer to the command "list", which Chunkyard asks after it was away. */
    private static final Pattern PLAYER_LIST = Pattern.compile("There are \\d+.* players online:(.*)");
    /** Since 1.21.2, unless its settings say otherwise, as those of Paper do. Nothing is printed when it goes on. */
    private static final Pattern PAUSED = Pattern.compile("Server empty for \\d+ seconds, pausing");
    /** The only thing besides a player that wakes it. */
    private static final Pattern SPRINTS = Pattern.compile("The game is sprinting");
    private static final Pattern BEHIND = Pattern.compile("Can't keep up! .*");
    /** Minecraft 1.12 says "world". */
    private static final Pattern SAVED = Pattern.compile("Saved the (?:game|world)");
    private static final Pattern CHAT = Pattern.compile("(?:<\\w+>|\\[[^\\]]+\\]|\\*) .*");
    private static final Pattern ADVANCEMENT = Pattern.compile(
            "\\w{1,16} has (?:made the advancement|completed the challenge|reached the goal) \\[.*\\]");
    private static final Pattern CRASHED = Pattern.compile(
            "(?:This crash report has been saved to|Encountered an unexpected exception|Failed to start the minecraft server).*");
    /** Forge prints a report about the crash first, and does not begin a new line after it. */
    private static final Pattern CRASHED_AFTER_REPORT = Pattern.compile(
            ".*\\[[^\\]]*/(?:ERROR|FATAL)\\](?: \\[[^\\]]*\\])?: Failed to start the minecraft server.*");

    /** What a server says about {@link chunkyard.core.server.port.ServerControl}, which would only confuse people. */
    private static final Pattern ABOUT_CHUNKYARD = Pattern.compile("RPC Connection #\\d+: .*");

    /** Paper goes on without a plugin that is broken, so nobody would notice. In the words of every version. */
    private static final Pattern NOT_LOADED = Pattern.compile("(?:.*Could not load (?:plugin )?'(?:plugins/)?([^']+)'.*"
            + "|.*Error loading plugin: .*'plugins/([^']+)'.*|.*Error occurred while enabling (.+?) \\(Is it up to date\\?\\))");
    private static final Pattern REASON = Pattern.compile("(?:[\\w$]+\\.)+[\\w$]*(?:Exception|Error): (.+)");
    /** How Minecraft and the mods write colours, and how NeoForge does it for a while. */
    private static final Pattern COLOR = Pattern.compile("§.|\\u001B\\[[\\d;]*m");

    /** What Fabric, Forge and NeoForge say before they list what is wrong. */
    private static final Pattern WRONG_MODS = Pattern.compile("Incompatible mods? found!.*"
            + "|Missing or unsupported mandatory dependencies:.*|.*\\.MissingModsException: .*"
            + "|.* \\([\\w-]+\\) has failed to load correctly.*|.*LoaderExceptionModCrash: .*");

    private LogReader() {
    }

    static LogLine read(Instant at, String colored) {
        String printed = COLOR.matcher(colored).replaceAll("");
        Matcher line = LINE.matcher(printed);
        if (line.matches()) {
            return new LogLine(at, kindOf(line.group(1), line.group(2)), line.group(2));
        }
        Matcher paper = PAPER_LINE.matcher(printed);
        if (paper.matches()) {
            String text = paper.group(3);
            Kind kind = kindOf(paper.group(1), text);
            boolean fromPlugin = kind == Kind.CHAT && paper.group(2) == null && PLUGIN.matcher(text).matches();
            return new LogLine(at, fromPlugin ? Kind.NORMAL : kind, text);
        }
        // The lines of a stack trace, and whatever Java itself has to say.
        return new LogLine(at, Kind.NORMAL, printed);
    }

    private static Kind kindOf(String level, String text) {
        return switch (level) {
            case "ERROR", "FATAL", "SEVERE" -> Kind.ERROR;
            case "WARN" -> Kind.WARNING;
            default -> kindOf(text);
        };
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
        return line.kind() == Kind.JOINED ? firstGroup(JOINED, line)
                : line.kind() == Kind.NORMAL ? firstGroup(LOGGED_IN, line) : Optional.empty();
    }

    static Optional<String> whoLeft(LogLine line) {
        return line.kind() == Kind.NORMAL
                ? firstGroup(LEFT, line).or(() -> firstGroup(DISCONNECTED, line))
                : Optional.empty();
    }

    static boolean isPaused(LogLine line) {
        return line.kind() == Kind.NORMAL && PAUSED.matcher(line.text()).matches();
    }

    static boolean isAwake(LogLine line) {
        return line.kind() == Kind.NORMAL && SPRINTS.matcher(line.text()).matches();
    }

    /** It says so when it falls behind, and if that goes on, only once a minute or less. */
    static boolean isBehind(LogLine line) {
        return line.kind() == Kind.WARNING && BEHIND.matcher(line.text()).matches();
    }

    static boolean isAboutChunkyard(LogLine line) {
        return line.kind() == Kind.NORMAL && ABOUT_CHUNKYARD.matcher(line.text()).matches();
    }

    static boolean isSaved(LogLine line) {
        return line.kind() == Kind.NORMAL && SAVED.matcher(line.text()).matches();
    }

    static boolean isCrash(LogLine line) {
        return line.kind() == Kind.ERROR && CRASHED.matcher(line.text()).matches()
                || line.kind() == Kind.NORMAL && CRASHED_AFTER_REPORT.matcher(line.text()).matches();
    }

    /** The file or the name of a plugin that the server goes on without. */
    static Optional<String> whatDidNotLoad(LogLine line) {
        Matcher matcher = NOT_LOADED.matcher(line.text());
        return line.kind() != Kind.ERROR || !matcher.matches() ? Optional.empty()
                : Stream.of(1, 2, 3).map(matcher::group).filter(Objects::nonNull).findFirst();
    }

    /** What stands in the line after that. */
    static Optional<String> reason(LogLine line) {
        return line.kind() == Kind.NORMAL ? firstGroup(REASON, line) : Optional.empty();
    }

    static boolean isAboutWrongMods(LogLine line) {
        return line.kind() != Kind.CHAT && WRONG_MODS.matcher(line.text()).matches();
    }

    static boolean isOutOfMemory(LogLine line) {
        return line.kind() != Kind.CHAT && line.text().contains("java.lang.OutOfMemoryError");
    }

    private static Optional<String> firstGroup(Pattern pattern, LogLine line) {
        Matcher matcher = pattern.matcher(line.text());
        return matcher.matches() ? Optional.of(matcher.group(1)) : Optional.empty();
    }
}
