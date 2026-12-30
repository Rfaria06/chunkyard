package chunkyard.core.server;

import java.util.regex.Pattern;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;

/** Asking for something that is already so is not an error, for example when two people press the same button. */
@UseCase
public final class ControlServer {

    private static final Pattern COMMAND = Pattern.compile("[^\\p{Cntrl}]{1,1000}");

    private final ServerFleet fleet;
    private final Diary diary;

    public ControlServer(ServerFleet fleet, Diary diary) {
        this.fleet = fleet;
        this.diary = diary;
    }

    public ServerNow start(Actor actor, ServerId id) {
        actor.requireHelper(id);
        ServerState before = fleet.now(id).status().state();
        ServerNow now = fleet.start(id);
        if (before == ServerState.OFF || before == ServerState.FAILED) {
            diary.note(actor, now.server(), What.STARTED);
        }
        return now;
    }

    /** Whoever is playing gets a countdown first, and the server saves its world before it ends. */
    public ServerNow stop(Actor actor, ServerId id) {
        actor.requireHelper(id);
        ServerState before = fleet.now(id).status().state();
        ServerNow now = fleet.stop(id);
        if (before == ServerState.STARTING || before == ServerState.ONLINE) {
            diary.note(actor, now.server(), What.STOPPED);
        }
        return now;
    }

    public ServerNow restart(Actor actor, ServerId id) {
        actor.requireHelper(id);
        ServerNow now = fleet.restart(id);
        diary.note(actor, now.server(), What.RESTARTED);
        return now;
    }

    /** People are used to the slash from the game, but the console does not want it. */
    public void type(Actor actor, ServerId id, String command) {
        actor.requireHelper(id);
        String typed = command.strip().replaceFirst("^/", "").strip();
        if (!COMMAND.matcher(typed).matches()) {
            throw new ChunkyardException(ErrorCode.COMMAND_INVALID);
        }
        fleet.type(id, typed);
        diary.note(actor, fleet.now(id).server(), What.COMMAND_TYPED, typed);
    }

    /** From then on, nobody sees the join page anymore who only has the old link. */
    public ServerNow renewJoinLink(Actor actor, ServerId id) {
        actor.requireAdmin();
        ServerNow now = fleet.renewJoinKey(id);
        diary.note(actor, now.server(), What.JOIN_LINK_RENEWED);
        return now;
    }
}
