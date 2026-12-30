package chunkyard.core.server;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import chunkyard.core.UseCase;
import chunkyard.core.account.AccessBook;
import chunkyard.core.account.AccountId;
import chunkyard.core.account.Actor;

/** Admins see every server, and everybody else the ones that they help on. */
@UseCase
public final class ViewServers {

    private final ServerFleet fleet;
    private final AccessBook access;

    public ViewServers(ServerFleet fleet, AccessBook access) {
        this.fleet = fleet;
        this.access = access;
    }

    public List<ServerNow> all(Actor actor) {
        return fleet.all().stream().filter(now -> actor.mayHelpOn(now.server().id())).toList();
    }

    public ServerNow one(Actor actor, ServerId id) {
        actor.requireHelper(id);
        return fleet.now(id);
    }

    /** How busy the server was today, and how many people were there. */
    public ServerDay day(Actor actor, ServerId id) {
        actor.requireHelper(id);
        return fleet.day(id);
    }

    /**
     * Tells the watcher about every server now and about every change from then on. Whoever gets another server to help on
     * hears about that one as well.
     *
     * @param console the server whose console is watched as well
     * @return ends the watching
     */
    public Runnable watch(Actor actor, Optional<ServerId> console, ServerWatcher watcher) {
        console.ifPresent(actor::requireHelper);
        if (actor.admin()) {
            return fleet.watch(watcher, console);
        }
        Filter filter = new Filter(actor.id(), console, watcher);
        Runnable stopAccess = access.watch(filter::accessChanged);
        Runnable stopFleet = fleet.watch(filter, console);
        return () -> {
            stopFleet.run();
            stopAccess.run();
        };
    }

    /** Only lets through what is about the servers that somebody helps on at that moment. */
    private final class Filter implements ServerWatcher {

        private final AccountId account;
        private final Optional<ServerId> console;
        private final ServerWatcher watcher;
        private final Set<ServerId> told = new HashSet<>();

        Filter(AccountId account, Optional<ServerId> console, ServerWatcher watcher) {
            this.account = account;
            this.console = console;
            this.watcher = watcher;
        }

        @Override
        public synchronized void changed(ServerNow now) {
            if (access.of(account).contains(now.server().id())) {
                told.add(now.server().id());
                watcher.changed(now);
            }
        }

        @Override
        public synchronized void gone(ServerId server) {
            if (told.remove(server)) {
                watcher.gone(server);
            }
        }

        private void accessChanged() {
            Set<ServerId> visible = access.of(account);
            synchronized (this) {
                List.copyOf(told).stream().filter(server -> !visible.contains(server)).forEach(this::gone);
            }
            fleet.all().stream().filter(now -> visible.contains(now.server().id())).forEach(this::changed);
        }

        @Override
        public void console(List<LogLine> lines) {
            if (mayRead()) {
                watcher.console(lines);
            }
        }

        @Override
        public void line(LogLine line) {
            if (mayRead()) {
                watcher.line(line);
            }
        }

        private boolean mayRead() {
            return console.filter(access.of(account)::contains).isPresent();
        }
    }
}
