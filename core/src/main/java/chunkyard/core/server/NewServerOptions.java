package chunkyard.core.server;

import java.util.List;

/**
 * What a new server can be made of.
 *
 * @param versions every Minecraft version Chunkyard can run, newest first
 */
public record NewServerOptions(List<String> versions, MemoryRange memory) {
}
