package chunkyard.core.server;

import java.util.Optional;

/** What a server is made of. All but the normal game can be extended with files that people choose. */
public enum ServerKind {
    /** Minecraft as Mojang makes it. */
    VANILLA("server.jar", null),
    /** Takes plugins. Friends join with the normal game. */
    PAPER("server.jar", "plugins"),
    /** Takes mods. Friends need the ones that add something new to the game. */
    FABRIC("fabric-server-launch.jar", "mods");

    private final String program;
    private final String extras;

    ServerKind(String program, String extras) {
        this.program = program;
        this.extras = extras;
    }

    /** What Java has to run, inside of the server's folder. */
    String program() {
        return program;
    }

    /** The folder for plugins or mods. Empty for the normal game, which takes neither. */
    public Optional<String> extras() {
        return Optional.ofNullable(extras);
    }

    /** Whether the Nether and the End have game rules of their own, so that a change has to be made in all of them. */
    public boolean hasRulesInEveryDimension() {
        return this == PAPER;
    }
}
