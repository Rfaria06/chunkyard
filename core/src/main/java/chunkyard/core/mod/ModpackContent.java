package chunkyard.core.mod;

import java.util.List;
import java.util.Optional;

import chunkyard.core.server.ServerKind;

/**
 * What a version of a modpack is made of.
 *
 * @param name    of the modpack, as it calls itself
 * @param number  of this version, as it calls itself
 * @param build   of the software that loads its mods
 * @param items   what has to be downloaded one by one
 * @param folders the folders in the file of the modpack whose content belongs into the folder of a server. What is in a
 *                later one wins
 */
public record ModpackContent(String name, String number, String minecraft, ServerKind kind, String build, List<Item> items,
        List<String> folders) {

    public ModpackContent {
        items = List.copyOf(items);
        folders = List.copyOf(folders);
    }

    /**
     * @param path       where it belongs in the folder of a server or of the game
     * @param checksum   SHA-1
     * @param size       in bytes
     * @param address    empty if its author wants that people download it themselves
     * @param page       where they can do that
     * @param forServers false if the makers of the modpack say that it only does something in the game of a player
     */
    public record Item(String path, String checksum, long size, Optional<String> address, String page,
            boolean forServers) {

        String file() {
            return path.substring(path.lastIndexOf('/') + 1);
        }
    }

    /** What somebody has to download by hand for the server. */
    public List<Item> missing() {
        return items.stream().filter(item -> item.forServers() && item.address().isEmpty()).toList();
    }
}
