package chunkyard.core.mod.port;

import chunkyard.core.mod.Source;

/** Asks a place for mods whether it accepts a key. Only the places that need one have it. */
public interface KeyCheck {

    Source source();

    /** @throws chunkyard.core.ChunkyardException with {@code SOURCE_KEY_WRONG}, or {@code MODS_UNREACHABLE} */
    void check(String key);
}
