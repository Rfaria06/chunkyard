package chunkyard.core.server;

import java.util.Collection;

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
    /** So few that the server hardly notices. */
    private static final int A_HANDFUL = 10;
    /** Java takes longer breaks with more. */
    private static final int MOST = 12 * STEP;

    /** @param all the memory of the computer */
    public static MemoryRange on(int all) {
        // The computer needs some for itself.
        int max = Math.max(LEAST, wholeSteps(all - STEP));
        // Rounded, because a computer with 16 GB reports a little less.
        return new MemoryRange(LEAST, Math.clamp(wholeSteps(all / 4 + STEP / 2), LEAST, PLENTY), max);
    }

    /**
     * For one more server. It should leave the others what they have, unless they are off.
     *
     * @param all the memory of the computer
     */
    public static MemoryRange beside(Collection<ServerNow> others, int all) {
        int taken = others.stream().map(ServerNow::server).filter(Server::wanted).mapToInt(Server::memory).sum();
        MemoryRange whole = on(all);
        return new MemoryRange(whole.min(), Math.clamp(whole.usual(), LEAST, on(Math.max(0, all - taken)).max()), whole.max());
    }

    /** What suits a group of friends on this computer who play with this many mods. */
    public int suiting(int mods) {
        return mods <= A_HANDFUL ? usual : Math.max(usual, Math.min(wishedFor(mods), max));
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
