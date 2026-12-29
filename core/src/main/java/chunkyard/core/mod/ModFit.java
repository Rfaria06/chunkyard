package chunkyard.core.mod;

import java.util.List;

/**
 * Whether a mod that is turned on can come along to another version of Minecraft.
 *
 * @param mod    as it is now
 * @param others the names of those that are in its way
 */
public record ModFit(Mod mod, Fit fit, List<String> others) {

    ModFit(Mod mod, Fit fit) {
        this(mod, fit, List.of());
    }

    /** Whether the server could only move without it. */
    public boolean isMissing() {
        return fit != Fit.READY && fit != Fit.UNKNOWN;
    }

    public enum Fit {
        READY,
        /** The catalog does not know this file, so nobody can say before the server has tried it. */
        UNKNOWN,
        /** Nobody has made a finished version of it yet. */
        NO_VERSION,
        /** It does not work without others that are missing themselves. */
        NEEDS_OTHERS,
        /** What there is of it does not get along with others. */
        CONFLICT
    }
}
