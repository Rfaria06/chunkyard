package chunkyard.core.mod;

import java.util.List;

import chunkyard.core.mod.ModpackContent.Item;

/**
 * What a new server with a modpack would be.
 *
 * @param mods    how many it has, also for the game of a player
 * @param memory  how much the server gets if nobody chooses, in megabytes. No more than this computer has
 * @param fit     whether this computer has as much to spare as the server should have
 * @param missing what somebody has to download by hand before the server can start
 */
public record ModpackDetails(ModpackRelease release, ModpackContent content, int mods, int memory, ModpackFound.Fit fit,
        List<Item> missing) {
}
