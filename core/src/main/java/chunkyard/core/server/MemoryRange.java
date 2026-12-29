package chunkyard.core.server;

/**
 * How much memory a server can have, in megabytes.
 *
 * @param usual what suits a group of friends on this computer
 */
public record MemoryRange(int min, int usual, int max) {

    private static final int LEAST = 2048;
    private static final int PLENTY = 4096;
    public static final int STEP = 1024;
    private static final int MODS_FOR_A_STEP = 70;
    /** Java takes longer breaks with more. */
    private static final int MOST = 12 * STEP;

    /** @param all the memory of the computer */
    public static MemoryRange on(int all) {
        // The computer needs some for itself.
        int max = Math.max(LEAST, wholeSteps(all - STEP));
        // Rounded, because a computer with 16 GB reports a little less.
        return new MemoryRange(LEAST, Math.clamp(wholeSteps(all / 4 + STEP / 2), LEAST, PLENTY), max);
    }

    /** What suits a group of friends with this many mods, whether a computer has that much or not. */
    public static int wishedFor(int mods) {
        return Math.min(PLENTY + (mods + MODS_FOR_A_STEP / 2) / MODS_FOR_A_STEP * STEP, MOST);
    }

    boolean contains(int memory) {
        return memory >= min && memory <= max;
    }

    private static int wholeSteps(int memory) {
        return memory / STEP * STEP;
    }
}
