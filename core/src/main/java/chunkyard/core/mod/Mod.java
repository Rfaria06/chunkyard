package chunkyard.core.mod;

import java.time.Instant;
import java.util.Optional;

/**
 * A mod or plugin of a server, which is one file in its folder.
 *
 * @param file     the name of the file. The same whether it is turned on or off
 * @param on       whether the server loads it
 * @param chosen   whether a person wanted it. Otherwise it is only there because another one needs it
 * @param modified when the file was written, to notice if somebody exchanges it by hand
 * @param release  what the catalog says about it. Empty if the catalog does not know this file
 */
public record Mod(String file, String name, String number, Friends friends, boolean on, boolean chosen, String sha1,
        long size, Instant modified, Optional<Release> release) {

    static Mod of(Release release, String file, boolean chosen) {
        return new Mod(file, release.name(), release.number(), release.friends(), true, chosen, release.jar().sha1(),
                release.jar().size(), Instant.EPOCH, Optional.of(release));
    }

    Mod on(boolean on) {
        return new Mod(file, name, number, friends, on, chosen, sha1, size, modified, release);
    }

    Mod modified(Instant modified) {
        return new Mod(file, name, number, friends, on, chosen, sha1, size, modified, release);
    }

    Mod known(Release release) {
        return new Mod(file, release.name(), release.number(), release.friends(), on, chosen, sha1, size, modified,
                Optional.of(release));
    }

    boolean is(String project) {
        return release.filter(known -> known.project().equals(project)).isPresent();
    }

    boolean needs(Mod other) {
        return release.isPresent() && other.release().isPresent()
                && release.get().needs().contains(other.release().get().project());
    }

    boolean conflictsWith(Mod other) {
        return release.isPresent() && other.release().isPresent()
                && (release.get().conflicts().contains(other.release().get().project())
                        || other.release().get().conflicts().contains(release.get().project()));
    }
}
