package chunkyard.core.mod;

import chunkyard.core.server.Server;

/**
 * Another version of Minecraft that a server gets with its next start.
 *
 * @param next the server as it will be
 * @param mods what becomes of its mods. The ones that are missing are turned off
 * @param by   the name of the person who wants it
 */
public record Upgrade(Server next, ModMove mods, String by) {
}
