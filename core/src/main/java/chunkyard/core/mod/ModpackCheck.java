package chunkyard.core.mod;

import java.util.List;

import chunkyard.core.mod.ModpackContent.Item;

/**
 * What an update of its modpack would mean for a server.
 *
 * @param java    the one it would run on
 * @param mods    how it looks for every mod that somebody has added, by name. Empty if nothing changes for them
 * @param missing what somebody has to download by hand first
 * @param free    how much room there is on the disk, in bytes
 * @param needed  how much of it the update needs at most, with the backup before it
 */
public record ModpackCheck(ModpackRelease release, ModpackContent content, int java, List<ModFit> mods, List<Item> missing,
        long free, long needed) {

    /** The mods that somebody has added and that cannot come along yet. */
    public List<ModFit> left() {
        return mods.stream().filter(ModFit::isMissing).toList();
    }

    public boolean hasRoom() {
        return free >= needed;
    }
}
