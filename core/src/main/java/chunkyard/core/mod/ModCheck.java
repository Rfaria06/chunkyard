package chunkyard.core.mod;

import java.util.List;

/**
 * What would happen if somebody added a mod.
 *
 * @param brings    the names of others that come along because it needs them
 * @param conflicts the names of those that do not work together with it
 */
public record ModCheck(String name, Friends friends, List<String> brings, List<String> conflicts) {
}
