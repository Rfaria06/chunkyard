package chunkyard.core.mod;

/** Where mods and modpacks come from. */
public enum Source {

    MODRINTH(""),
    /**
     * Only for whoever has a key from its makers. They do not allow to keep anything that they say, so Chunkyard only writes
     * down the numbers of what is installed, and otherwise goes by the files themselves.
     */
    CURSEFORGE("curseforge:");

    private final String mark;

    Source(String mark) {
        this.mark = mark;
    }

    /** What the names of its mods, their releases and their files begin with, so that nobody mixes them up. */
    public String mark() {
        return mark;
    }

    /** @param name of a mod, of a release or of a file */
    static Source of(String name) {
        return name.startsWith(CURSEFORGE.mark) ? CURSEFORGE : MODRINTH;
    }
}
