package chunkyard.core.mod;

import java.util.List;
import java.util.Optional;

/** What becomes of the mods of a server with another version of Minecraft. */
public final class ModMove {

    /** For a server that has none. */
    public static final ModMove NOTHING = new ModMove(List.of(), Changes.NONE);

    private final List<ModFit> mods;
    private final Changes changes;

    /** @param changes update everything that is ready, and turn off what is missing */
    ModMove(List<ModFit> mods, Changes changes) {
        this.mods = List.copyOf(mods);
        this.changes = changes;
    }

    /** Every mod that is turned on, by name. */
    public List<ModFit> mods() {
        return mods;
    }

    public List<ModFit> missing() {
        return mods.stream().filter(ModFit::isMissing).toList();
    }

    Changes changes() {
        return changes;
    }

    /** How much there is to download, in bytes. */
    public long size() {
        return changes.wishes().values().stream()
                .flatMap(Optional::stream)
                .filter(Mod::on)
                .mapToLong(Mod::size)
                .sum();
    }
}
