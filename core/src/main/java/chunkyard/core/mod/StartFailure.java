package chunkyard.core.mod;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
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

    /** Which mod could not be loaded. What was wrong follows in the next lines. */
    private static final Pattern NOT_LOADED = Pattern.compile("(?:.* \\(([\\w-]+)\\) has failed to load correctly"
            + "|.*Caught exception from .+ \\(([\\w-]+)\\)|.*Could not execute entrypoint stage .*, provided by '([\\w-]+)'"
            + "|.*Mixin \\[.* from mod ([\\w-]+)\\].* FAILED).*");
    /** Nothing of this is there on a server. */
    private static final Pattern ONLY_IN_THE_GAME = Pattern.compile(".*(?:net[./]minecraft[./]client[./]"
            + "|com[./]mojang[./]blaze3d|org[./]lwjgl|for invalid dist DEDICATED_SERVER|in environment type SERVER).*");
    /** Far enough for every cause of a mistake, with where in the program it happened. */
    private static final int LINES_ABOUT_ONE = 80;

    /** Who needs what, as Fabric, Forge and the old Forge say it. */
    private static final List<Pattern> MISSING = List.of(
            Pattern.compile("\\s+- Mod '.*' \\((?<by>[\\w-]+)\\) .* requires .* of (?:mod )?(?:'.*' \\()?(?<what>[\\w-]+)\\)?,"
                    + " which is missing!"),
            Pattern.compile("\\s+Mod ID: '(?<what>[^']+)', Requested by: '(?<by>[^']+)', .*'\\[MISSING\\]'.*"),
            Pattern.compile(".*MissingModsException: Mod (?<by>[\\w-]+) \\(.*\\) requires \\[(?<what>[\\w-]+).*"));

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

    /** The mods that look for something which only the game of a player has, by what the server calls them. */
    Set<String> onlyForPlayers() {
        Set<String> found = new LinkedHashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            Optional<String> mod = notLoaded(lines.get(i));
            if (mod.isPresent() && (ONLY_IN_THE_GAME.matcher(lines.get(i)).matches()
                    || lines.stream().skip(i + 1L).limit(LINES_ABOUT_ONE).takeWhile(line -> notLoaded(line).isEmpty())
                            .anyMatch(line -> ONLY_IN_THE_GAME.matcher(line).matches()))) {
                found.add(mod.get());
            }
        }
        return found;
    }

    private static Optional<String> notLoaded(String line) {
        Matcher matcher = NOT_LOADED.matcher(line);
        return !matcher.matches() ? Optional.empty()
                : IntStream.rangeClosed(1, matcher.groupCount()).mapToObj(matcher::group).filter(Objects::nonNull)
                        .findFirst();
    }

    /** Which mods do not work without another one that is not there, all by what the server calls them. */
    List<Missing> missing() {
        return lines.stream()
                .flatMap(line -> MISSING.stream().map(pattern -> pattern.matcher(line)).filter(Matcher::matches))
                .map(line -> new Missing(line.group("what"), line.group("by")))
                .distinct()
                .toList();
    }

    record Missing(String what, String by) {
    }
}
