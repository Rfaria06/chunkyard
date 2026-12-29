package chunkyard.core.upgrade;

import java.time.Instant;

/**
 * The version of Minecraft that a server could get next, as it was when Chunkyard looked for the last time.
 *
 * @param software whether what loads the plugins or mods is ready for it
 * @param missing  how many mods or plugins are not
 */
public record NextVersion(String version, boolean software, int missing, Instant lookedAt) {

    static NextVersion of(UpgradeCheck check, Instant now) {
        return new NextVersion(check.version(), check.software(), check.missing().size(), now);
    }

    public boolean isReady() {
        return software && missing == 0;
    }
}
