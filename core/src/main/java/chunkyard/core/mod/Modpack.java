package chunkyard.core.mod;

import java.util.List;
import java.util.Map;

/**
 * The modpack that a server is made from.
 *
 * @param project of the modpack. Never changes, not even with the name
 * @param release which version of it the server has
 * @param name    of the modpack, as it calls itself
 * @param number  what its makers call this version
 * @param page    where people can read about this version
 * @param files   everything that it has put into the folder of the server, with the SHA-1 that each file had then
 * @param leftOut the mods that the server goes without, because they only do something in the game of a player
 */
public record Modpack(Source source, String project, String release, String name, String number, String page,
        Map<String, String> files, List<Mod> leftOut) {

    public Modpack {
        files = Map.copyOf(files);
        leftOut = List.copyOf(leftOut);
    }
}
