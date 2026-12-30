package chunkyard.core.arrival;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import chunkyard.core.server.MemoryRange;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;

/**
 * What Chunkyard has found in a zip that somebody wants to make a server from.
 *
 * @param id       what to call it when the server is made
 * @param name     what the server or its world was called
 * @param onlyWorld whether there is a world and nothing else
 * @param kind     what the server was made of, or the kind that fits the world
 * @param played   the version of Minecraft that has played it for the last time. Empty if nothing in there says it
 * @param versions for every kind of server, the versions of Minecraft that can open it, newest first
 * @param worlds   how many there are
 * @param mods     how many mods or plugins there are
 * @param size     of everything that the server gets, in bytes
 * @param memory   what a server can have here
 * @param usual    how much of it suits this one, in megabytes
 */
public record FoundServer(ServerId id, String name, boolean onlyWorld, ServerKind kind, Optional<String> played,
        Map<ServerKind, List<String>> versions, int worlds, int mods, long size, MemoryRange memory, int usual) {

    /** Whether the world was played with mods that are not in the zip, so that a part of it would get lost without them. */
    public boolean lacksMods() {
        return onlyWorld && kind.changesTheGameOfFriends();
    }
}
