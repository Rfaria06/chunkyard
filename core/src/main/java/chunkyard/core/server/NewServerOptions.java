package chunkyard.core.server;

import java.util.List;
import java.util.Map;

/**
 * What a new server can be made of.
 *
 * @param versions   for every kind of server, the Minecraft versions it can run, newest first. Empty for a kind whose makers
 *                 do not answer right now
 * @param unfinished what each of them can run in addition if somebody does not mind that a part of it is not finished yet
 */
public record NewServerOptions(Map<ServerKind, List<String>> versions, Map<ServerKind, List<String>> unfinished,
        MemoryRange memory) {
}
