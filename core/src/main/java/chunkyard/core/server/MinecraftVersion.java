package chunkyard.core.server;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The number of a version, such as 1.21.11 or 26.4. While one is still being made, it has a stage behind it, as in
 * 26.5-snapshot-3.
 */
public record MinecraftVersion(String name) implements Comparable<MinecraftVersion> {

    private static final Pattern FINISHED = Pattern.compile("\\d{1,4}(?:\\.\\d{1,4}){1,2}");
    /** Until 1.21, the last stages had no second line in their name. */
    private static final Pattern UNFINISHED = Pattern.compile("(" + FINISHED + ")-(snapshot|pre|rc)-?(\\d{1,4})");
    private static final List<String> STAGES = List.of("snapshot", "pre", "rc");
    /** Comes after every stage. */
    private static final int[] DONE = {STAGES.size(), 0};

    public MinecraftVersion {
        if (!isKnown(name)) {
            throw new IllegalArgumentException(name + " does not say what it comes before or after");
        }
    }

    public static boolean isFinished(String name) {
        return FINISHED.matcher(name).matches();
    }

    /** Whether the name says what the version comes before and after. The snapshots before 26.1 did not. */
    public static boolean isKnown(String name) {
        return isFinished(name) || UNFINISHED.matcher(name).matches();
    }

    public boolean isAtLeast(String other) {
        return compareTo(new MinecraftVersion(other)) >= 0;
    }

    /** A missing last part counts as less than any other, as 26.4 came before 26.4.1. */
    @Override
    public int compareTo(MinecraftVersion other) {
        return Comparator.comparing(MinecraftVersion::parts, Arrays::compare)
                .thenComparing(MinecraftVersion::stage, Arrays::compare)
                .compare(this, other);
    }

    private int[] parts() {
        Matcher unfinished = UNFINISHED.matcher(name);
        String number = unfinished.matches() ? unfinished.group(1) : name;
        return Pattern.compile("\\.").splitAsStream(number).mapToInt(Integer::parseInt).toArray();
    }

    private int[] stage() {
        Matcher unfinished = UNFINISHED.matcher(name);
        return unfinished.matches()
                ? new int[] {STAGES.indexOf(unfinished.group(2)), Integer.parseInt(unfinished.group(3))} : DONE;
    }
}
