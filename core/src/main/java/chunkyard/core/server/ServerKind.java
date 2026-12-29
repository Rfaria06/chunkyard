package chunkyard.core.server;

import java.util.Optional;

/** What a server is made of. All but the normal game can be extended with files that people choose. */
public enum ServerKind {
    /** Minecraft as Mojang makes it. */
    VANILLA("server.jar", null),
    /** Takes plugins. Friends join with the normal game. */
    PAPER("server.jar", "plugins"),
    /** Takes mods. Friends need the ones that add something new to the game. */
    FABRIC("fabric-server-launch.jar", "mods"),
    /** Takes other mods than Fabric does. */
    NEOFORGE(null, "mods"),
    /** Where NeoForge comes from. Takes mods as well, mostly for older versions of Minecraft. */
    FORGE(null, "mods");

    private final String program;
    private final String extras;

    ServerKind(String program, String extras) {
        this.program = program;
        this.extras = extras;
    }

    /** What Java has to run, inside of the server's folder. Empty if that is another one for every build. */
    Optional<String> program() {
        return Optional.ofNullable(program);
    }

    /** The folder for plugins or mods. Empty for the normal game, which takes neither. */
    public Optional<String> extras() {
        return Optional.ofNullable(extras);
    }

    /** Whether friends may need the same as the server, and not only the normal game. */
    public boolean changesTheGameOfFriends() {
        return "mods".equals(extras);
    }

    /** Whether the Nether and the End have game rules of their own, so that a change has to be made in all of them. */
    public boolean hasRulesInEveryDimension() {
        return this == PAPER;
    }
}
