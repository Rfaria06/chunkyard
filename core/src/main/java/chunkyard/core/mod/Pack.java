package chunkyard.core.mod;

import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import chunkyard.core.server.ServerKind;

/**
 * Everything a friend needs to play on a server, for one file that their launcher can install.
 *
 * @param name      of the server
 * @param minecraft the version of the game
 * @param software  the build of what loads the mods
 * @param address   what friends type into Minecraft. Empty if the pack is not for a certain server
 * @param modpack   the modpack that the parts come on top of, if there is one
 */
public record Pack(String name, String minecraft, ServerKind kind, String software, String address, List<Part> parts,
        Optional<Base> modpack) {

    /**
     * @param content the file with everything about the modpack, as it comes from its catalog
     * @param without which of its files the server does without, by where they belong
     */
    public record Base(Supplier<InputStream> content, Set<String> without) {
    }

    /**
     * @param needed  whether nobody can join without it
     * @param content only for a mod that the catalog does not know, as everybody can get the others from there
     */
    public record Part(Mod mod, boolean needed, Supplier<InputStream> content) {
    }
}
