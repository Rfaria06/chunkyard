package chunkyard.core.server;

import java.util.List;
import java.util.Optional;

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
        return fleet.now(id);
    }

    /** How busy the server was today, and how many people were there. */
    public ServerDay day(Actor actor, ServerId id) {
        actor.requireAdmin();
        return fleet.day(id);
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
