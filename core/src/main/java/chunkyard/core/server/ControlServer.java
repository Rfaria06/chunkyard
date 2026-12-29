package chunkyard.core.server;

import java.util.regex.Pattern;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;

/** Asking for something that is already so is not an error, for example when two people press the same button. */
@UseCase
public final class ControlServer {

    private static final Pattern COMMAND = Pattern.compile("[^\\p{Cntrl}]{1,1000}");

    private final ServerFleet fleet;

    public ControlServer(ServerFleet fleet) {
        this.fleet = fleet;
    }

    public ServerNow start(Actor actor, ServerId id) {
        actor.requireAdmin();
        return fleet.start(id);
    }

    /** Whoever is playing gets a countdown first, and the server saves its world before it ends. */
    public ServerNow stop(Actor actor, ServerId id) {
        actor.requireAdmin();
        return fleet.stop(id);
    }

    public ServerNow restart(Actor actor, ServerId id) {
        actor.requireAdmin();
        return fleet.restart(id);
    }

    /** People are used to the slash from the game, but the console does not want it. */
    public void type(Actor actor, ServerId id, String command) {
        actor.requireAdmin();
        String typed = command.strip().replaceFirst("^/", "").strip();
        if (!COMMAND.matcher(typed).matches()) {
            throw new ChunkyardException(ErrorCode.COMMAND_INVALID);
        }
        fleet.type(id, typed);
    }
}
