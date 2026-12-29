package chunkyard.core.mod;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import chunkyard.core.server.LogLine;

/** Understands why a server did not get through its start with its mods, as far as it says so. */
final class StartFailure {

    /** Fabric explains what is wrong in sentences for people. Before them, it lists what it would try. */
    private static final String FABRIC = "More details:";
    private static final Pattern FABRIC_REASON = Pattern.compile("\\s+- (.+)");
    /** The same for all others, which say it anywhere. */
    private static final List<Pattern> REASONS = List.of(
            Pattern.compile(".*(Could not execute entrypoint stage .*, provided by '.+').*"),
            Pattern.compile(".*?\\b(Mod [\\w-]+(?: \\([^)]*\\))? requires .+)"),
            Pattern.compile("(?:.*: )?[\\s-]*(\\S.* \\([\\w-]+\\) has failed to load correctly).*"),
            Pattern.compile(".*(Caught exception from .+ \\([\\w-]+\\)).*"));
    private static final int MOST_REASONS = 10;

    private final List<String> lines;

    StartFailure(List<LogLine> log) {
        this.lines = log.stream().map(LogLine::text).toList();
    }

    /** In the words of the server, one for each problem. Empty if it has nothing to say about its mods. */
    List<String> reasons() {
        int start = lines.lastIndexOf(FABRIC);
        Stream<String> reasons = start >= 0
                ? lines.stream().skip(start + 1L).map(FABRIC_REASON::matcher).takeWhile(Matcher::matches)
                        .map(reason -> reason.group(1))
                : lines.stream().flatMap(line -> REASONS.stream().map(pattern -> pattern.matcher(line))
                        .filter(Matcher::matches).map(reason -> reason.group(1)));
        return reasons.map(String::strip).distinct().limit(MOST_REASONS).toList();
    }
}
