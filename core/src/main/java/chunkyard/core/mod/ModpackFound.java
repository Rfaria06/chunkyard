package chunkyard.core.mod;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * A modpack together with what it would mean for this computer.
 *
 * @param memory how much a server should have for it, in megabytes. Empty if nobody knows how many mods it has
 * @param fit    whether this computer has that much
 */
public record ModpackFound(ModpackOffer offer, OptionalInt memory, Optional<Fit> fit) {

    public enum Fit {
        FITS,
        /** Only if other servers that are on right now are stopped, or if it gets less than it should have. */
        TIGHT
    }
}
