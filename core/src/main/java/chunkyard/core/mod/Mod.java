package chunkyard.core.mod;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import chunkyard.core.mod.port.JarReader.Label;

/**
 * A mod or plugin of a server, which is one file in its folder.
 *
 * @param file     the name of the file. The same whether it is turned on or off
 * @param on       whether the server loads it
 * @param outdated whether it was turned off because it had no version for the Minecraft of the server. Its next update
 *                 turns it on again
 * @param chosen   whether a person wanted it. Otherwise it is only there because another one needs it
 * @param packed   whether it is part of the modpack that the server is made from, and changes together with it
 * @param modified when the file was written, to notice if somebody exchanges it by hand
 * @param release  what the catalog says about it. Empty if the catalog does not know this file
 */
public record Mod(String file, String name, String number, Friends friends, boolean on, boolean outdated, boolean chosen,
        boolean packed, String sha1, long size, Instant modified, Optional<Release> release) {

    static Mod of(Release release, String file, boolean chosen) {
        return new Mod(file, release.name(), release.number(), release.friends(), true, false, chosen, false,
                release.jar().sha1(), release.jar().size(), Instant.EPOCH, Optional.of(release));
    }

    /** For a file that the catalog does not know. */
    static Mod unknown(Label label, String file, String sha1, long size) {
        return new Mod(file, label.name(), label.number(), label.friends(), true, false, true, false, sha1, size,
                Instant.EPOCH, Optional.empty());
    }

    /** Whoever turns it on by hand wants to try it as it is. */
    Mod on(boolean on) {
        return new Mod(file, name, number, friends, on, outdated && !on, chosen, packed, sha1, size, modified, release);
    }

    Mod leftBehind() {
        return new Mod(file, name, number, friends, false, true, chosen, packed, sha1, size, modified, release);
    }

    /** Nobody has chosen what a modpack brings along. */
    Mod packed(boolean packed) {
        return new Mod(file, name, number, friends, on, outdated, chosen && !packed, packed, sha1, size, modified, release);
    }

    Mod modified(Instant modified) {
        return new Mod(file, name, number, friends, on, outdated, chosen, packed, sha1, size, modified, release);
    }

    /** As its file says, and not the catalog. */
    Mod described(Label label) {
        return new Mod(file, label.name(), label.number(), label.friends(), on, outdated, chosen, packed, sha1, size,
                modified, release);
    }

    /** @param names what some of the projects that it needs are called somewhere else. Empty if nobody knows them there */
    Mod needing(Map<String, String> names) {
        return new Mod(file, name, number, friends, on, outdated, chosen, packed, sha1, size, modified,
                release.map(one -> new Release(one.project(), one.id(), one.name(), one.number(), one.maturity(),
                        one.published(), one.friends(),
                        one.needs().stream().map(need -> names.getOrDefault(need, need)).filter(need -> !need.isEmpty())
                                .toList(),
                        one.conflicts(), one.page(), one.jar())));
    }

    Mod known(Release release) {
        return new Mod(file, release.name(), release.number(), release.friends(), on, outdated, chosen, packed, sha1, size,
                modified, Optional.of(release));
    }

    boolean is(String project) {
        return release.filter(known -> known.project().equals(project)).isPresent();
    }

    /** Whether the other one is a version of the same mod. */
    boolean isSameAs(Mod other) {
        return file.equals(other.file()) || release.isPresent() && other.is(release.get().project());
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
