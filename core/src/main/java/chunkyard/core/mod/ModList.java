package chunkyard.core.mod;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Everything about the mods or plugins of a server.
 *
 * @param build    of the software that loads them. Empty until the server has it
 * @param newBuild of the same, if it is newer
 * @param waiting  whether anything changes with the next start
 * @param stopped  whether that only happens once somebody says so, because the server did not start with it
 * @param notLoaded which plugins the running server goes on without, by file or name, with the reason if it said one
 * @param moreMemory how much would suit the server with all of these, in megabytes, if it has less
 * @param lookedAt when Chunkyard looked for updates for the last time
 */
public record ModList(List<ModNow> mods, Optional<String> build, Optional<NewBuild> newBuild, boolean waiting,
        boolean stopped, Optional<Setback> setback, Map<String, String> notLoaded, Optional<Instant> lookedAt,
        OptionalInt moreMemory) {

    /** @param waiting whether the server gets it with its next start */
    public record NewBuild(String name, boolean waiting) {
    }
}
