package chunkyard.core.mod;

import java.util.Optional;

import chunkyard.core.server.Server;

/**
 * Another version of Minecraft or of its modpack that a server gets with its next start.
 *
 * @param next    the server as it will be. After an update of its modpack, that only becomes clear on the way
 * @param mods    what becomes of its mods. The ones that are missing are turned off
 * @param by      the name of the person who wants it
 * @param modpack the version of the modpack, which also decides about Minecraft and most mods
 */
public record Upgrade(Server next, ModMove mods, String by, Optional<ModpackRelease> modpack) {

    public Upgrade(Server next, ModMove mods, String by) {
        this(next, mods, by, Optional.empty());
    }
}
