package chunkyard.core.upgrade;

import java.util.List;

import chunkyard.core.mod.ModFit;

/**
 * Whether a server can move to another version of Minecraft.
 *
 * @param java     the one it would run on
 * @param software whether what loads the plugins or mods is ready. Always true for the normal game
 * @param finished whether the makers of that and of Minecraft call it finished
 * @param mods     how it looks for every mod or plugin that is turned on, by name
 * @param free     how much room there is on the disk, in bytes
 * @param needed   how much of it an upgrade needs, with the backup before it
 */
public record UpgradeCheck(String version, int java, boolean software, boolean finished, List<ModFit> mods, long free, long needed) {

    public UpgradeCheck {
        mods = List.copyOf(mods);
    }

    /** The mods or plugins that cannot come along yet. */
    public List<ModFit> missing() {
        return mods.stream().filter(ModFit::isMissing).toList();
    }

    public boolean hasRoom() {
        return free >= needed;
    }

    /** Whether all of it can move. That only takes room on the disk, which nobody has to wait for. */
    public boolean isReady() {
        return software && missing().isEmpty();
    }
}
