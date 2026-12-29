package chunkyard.core.server;

import java.util.Arrays;
import java.util.regex.Pattern;

/** The number of a finished version, such as 1.21.11 or 26.4. */
public record MinecraftVersion(String name) implements Comparable<MinecraftVersion> {

    private static final Pattern FINISHED = Pattern.compile("\\d{1,4}(?:\\.\\d{1,4}){1,2}");

    public MinecraftVersion {
        if (!isFinished(name)) {
            throw new IllegalArgumentException(name + " is no finished version");
        }
    }

    /** False for the snapshots in between, whose names do not say what they come before or after. */
    public static boolean isFinished(String name) {
        return FINISHED.matcher(name).matches();
    }

    public boolean isAtLeast(String other) {
        return compareTo(new MinecraftVersion(other)) >= 0;
    }

    /** A missing last part counts as less than any other, as 26.4 came before 26.4.1. */
    @Override
    public int compareTo(MinecraftVersion other) {
        return Arrays.compare(parts(), other.parts());
    }

    private int[] parts() {
        return Pattern.compile("\\.").splitAsStream(name).mapToInt(Integer::parseInt).toArray();
    }
}
