package chunkyard.core.mod;

import java.util.List;
import java.util.Optional;

/**
 * A mod or plugin of a server together with what is going on with it.
 *
 * @param mod      as it is, or as it will be if it is not there yet
 * @param friends  what friends have to do about it, given everything else on the server
 * @param waiting  what happens to it with the next start
 * @param next     the number of the version it gets then, only for {@link Waiting#UPDATE}
 * @param update   a newer version that nobody has asked for yet
 * @param neededBy the names of others that do not work without it
 */
public record ModNow(ModId id, Mod mod, Friends friends, Optional<Waiting> waiting, Optional<String> next,
        Optional<Release> update, List<String> neededBy) {

    public enum Waiting {
        ADD, UPDATE, REMOVE, TURN_ON, TURN_OFF
    }
}
