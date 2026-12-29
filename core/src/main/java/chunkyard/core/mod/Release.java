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
 * @param page      where people can read about the mod, or get this version if they have to do that themselves
 */
public record Release(String project, String id, String name, String number, Maturity maturity, Instant published,
        Friends friends, List<String> needs, List<String> conflicts, String page, Jar jar) {

    public Release {
        needs = List.copyOf(needs);
        conflicts = List.copyOf(conflicts);
    }

    /**
     * @param address empty if its author wants that people download it themselves
     * @param size    in bytes
     */
    public record Jar(String name, String address, String sha1, String sha512, long size) {
    }

    /**
     * What Chunkyard knows about a mod from CurseForge that is here already. Apart from the numbers, all of it comes from the
     * file.
     *
     * @param needs  the mods that came along with it
     * @param byHand whether a person had to download it
     */
    static Release noted(String project, String id, List<String> needs, boolean byHand, Mod mod) {
        return new Release(project, id, mod.name(), mod.number(), Maturity.RELEASE, Instant.EPOCH, mod.friends(), needs,
                List.of(), "https://www.curseforge.com/projects/" + project.substring(Source.CURSEFORGE.mark().length()),
                new Jar(mod.file(), byHand ? "" : id, mod.sha1(), "", mod.size()));
    }

    public Source source() {
        return Source.of(project);
    }

    /** Whether only a person can download it. */
    public boolean isByHand() {
        return jar.address().isEmpty();
    }

    /** Whether this is a later version of the same mod. */
    boolean isAfter(Release other) {
        return source() == Source.CURSEFORGE ? count() > other.count() : published.isAfter(other.published());
    }

    /** CurseForge counts all of its files, and that number is the last part of the id. */
    private long count() {
        return Long.parseLong(id.substring(id.lastIndexOf(':') + 1));
    }
}
