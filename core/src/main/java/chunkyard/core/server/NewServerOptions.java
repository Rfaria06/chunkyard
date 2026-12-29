package chunkyard.core.server;

import java.util.List;
import java.util.Map;

/**
 * What a new server can be made of.
 *
 * @param versions for every kind of server, the Minecraft versions it can run, newest first. Empty for a kind whose makers
 *                 do not answer right now
 */
public record NewServerOptions(Map<ServerKind, List<String>> versions, MemoryRange memory) {
}
