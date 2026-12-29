package chunkyard.core.mod;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What was newer than the mods of a server when Chunkyard looked for the last time.
 *
 * @param releases by project
 * @param software the newest build of what loads the mods, if it was not the one the server had
 */
record Updates(Optional<Instant> lookedAt, Map<String, Release> releases, Optional<String> software) {

    static final Updates UNKNOWN = new Updates(Optional.empty(), Map.of(), Optional.empty());

    /** Empty if somebody has updated it since then, or if the update would not get along with another mod. */
    Optional<Release> of(Mod mod, List<Mod> all) {
        return mod.release()
                .flatMap(known -> Optional.ofNullable(releases.get(known.project()))
                        .filter(newest -> newest.published().isAfter(known.published())))
                .filter(newest -> {
                    Mod updated = Mod.of(newest, newest.jar().name(), mod.chosen());
                    return all.stream().filter(other -> other != mod).noneMatch(updated::conflictsWith);
                });
    }
}
