package chunkyard.core.mod;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * A modpack that somebody can play on a server.
 *
 * @param text      one sentence about it
 * @param minecraft the version of the game that its newest release is for
 * @param mods      how many it has. Empty if its catalog does not say so before somebody looks closer
 * @param page      where people can read more about it
 */
public record ModpackOffer(Source source, String project, String name, String text, Optional<String> minecraft,
        OptionalInt mods, long downloads, String page) {
}
