package chunkyard.core.server;

import java.util.List;
import java.util.Optional;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;

/** Only admins see servers so far, because nobody can be given access to one yet. */
@UseCase
public final class ViewServers {

    private final ServerFleet fleet;

    public ViewServers(ServerFleet fleet) {
        this.fleet = fleet;
    }

    public List<ServerNow> all(Actor actor) {
        return actor.admin() ? fleet.all() : List.of();
    }

    public ServerNow one(Actor actor, ServerId id) {
        actor.requireAdmin();
        return fleet.find(id).orElseThrow(() -> new ChunkyardException(ErrorCode.SERVER_NOT_FOUND));
    }

    /**
     * Tells the watcher about every server now and about every change from then on.
     *
     * @param console the server whose console is watched as well
     * @return ends the watching
     */
    public Runnable watch(Actor actor, Optional<ServerId> console, ServerWatcher watcher) {
        if (console.isPresent()) {
            actor.requireAdmin();
        }
        return actor.admin() ? fleet.watch(watcher, console) : () -> {
        };
    }
}
