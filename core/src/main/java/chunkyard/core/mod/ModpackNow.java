package chunkyard.core.mod;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import chunkyard.core.mod.ModpackContent.Item;

/**
 * The modpack of a server together with what is going on with it.
 *
 * @param installed whether the server has it. Otherwise it gets it with its first start
 * @param mods      how many of its mods the server loads
 * @param leftOut   the names of those that it goes without, because they only do something in the game of a player
 * @param missing   what somebody has to download by hand before the server can have it, or its update
 * @param newer     a newer version that nobody has asked for yet
 * @param reminder  whether Chunkyard tells people about that one
 * @param last      the last update, as long as it can be undone
 * @param setback   why the last update did not work out
 */
public record ModpackNow(Source source, String project, String name, String number, String page, boolean installed, int mods,
        List<String> leftOut, List<Item> missing, Optional<ModpackRelease> newer, boolean reminder, Optional<Done> last,
        Optional<UpgradeSetback> setback) {

    /**
     * @param from   the number of the version before
     * @param by     the name of the person who wanted it
     * @param played how long somebody has played since then
     */
    public record Done(String from, Instant at, Optional<String> by, Duration played) {
    }
}
