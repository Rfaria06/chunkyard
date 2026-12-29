package chunkyard.core.server;

import java.util.List;

/**
 * What a new server can be made of.
 *
 * @param versions        every Minecraft version Chunkyard can run, newest first
 * @param suggestedMemory in megabytes, like the other two
 */
public record NewServerOptions(List<String> versions, int suggestedMemory, int minMemory, int maxMemory) {
}
