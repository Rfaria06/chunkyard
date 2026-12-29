package chunkyard.core.mod;

import java.util.List;

/**
 * What would happen if somebody added a mod, or got its update.
 *
 * @param brings    the names of others that come along because it needs them
 * @param conflicts the names of those that do not work together with it
 * @param byHand    what somebody has to download first, because its author does not let other programs do that
 */
public record ModCheck(String name, Friends friends, List<String> brings, List<String> conflicts, List<ByHand> byHand) {

    /**
     * @param name of the mod
     * @param page where people can download it
     */
    public record ByHand(String name, String file, String page) {
    }
}
