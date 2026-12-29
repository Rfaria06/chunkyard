package chunkyard.core.mod;

import java.time.Instant;
import java.util.List;

/**
 * One version of a mod or plugin, as the catalog offers it.
 *
 * @param project   the mod it is a version of. Never changes, not even with the name
 * @param name      of the mod
 * @param number    what its makers call this version. Only good for reading, as everybody counts in their own way
 * @param needs     the projects it does not work without
 * @param conflicts the projects it does not work together with
 * @param page      where people can read about the mod
 */
public record Release(String project, String id, String name, String number, Maturity maturity, Instant published,
        Friends friends, List<String> needs, List<String> conflicts, String page, Jar jar) {

    public Release {
        needs = List.copyOf(needs);
        conflicts = List.copyOf(conflicts);
    }

    /** @param size in bytes */
    public record Jar(String name, String address, String sha1, String sha512, long size) {
    }
}
