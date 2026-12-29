package chunkyard.core.player;

/** What somebody may do in the game. Minecraft calls everyone but a player an operator, and tells them apart by levels. */
public enum Role {
    PLAYER(0),
    /** May look after people, but not end the server. */
    MODERATOR(3),
    OPERATOR(4);

    private final int level;

    Role(int level) {
        this.level = level;
    }

    public int level() {
        return level;
    }

    /** Somebody can have given a level that Chunkyard never gives. */
    static Role of(int level) {
        return level >= OPERATOR.level ? OPERATOR : level > 0 ? MODERATOR : PLAYER;
    }
}
