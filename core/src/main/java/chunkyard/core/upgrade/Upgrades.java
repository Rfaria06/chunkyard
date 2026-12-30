package chunkyard.core.upgrade;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import chunkyard.core.backup.BackupId;
import chunkyard.core.mod.UpgradeSetback;

/**
 * Everything about the versions of Minecraft that a server had and can get.
 *
 * @param friends  the versions of the game that friends can join with, newest first
 * @param daring   whether versions that are not finished yet count as well
 * @param newer    every version that is newer than the server's, newest first
 * @param next     the best one of them. Empty if there is none, or if nobody could look yet
 * @param reminder whether Chunkyard tells people about that one
 * @param last     the last upgrade, as long as it can be undone
 * @param setback  why the last try did not work out
 */
public record Upgrades(List<String> friends, boolean daring, List<String> newer, Optional<NextVersion> next, boolean reminder,
        Optional<Done> last, Optional<UpgradeSetback> setback) {

    /**
     * @param from   the version before
     * @param by     the name of the person who wanted it
     * @param backup holds the server as it was right before
     * @param played how long somebody has played since then
     */
    public record Done(String from, Instant at, Optional<String> by, BackupId backup, Duration played) {
    }
}
