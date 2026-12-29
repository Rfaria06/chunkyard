package chunkyard.core.server;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

import chunkyard.core.ErrorCode;
import chunkyard.core.server.LogLine.Kind;
import chunkyard.core.server.port.ServerRuntime.RunEnd;

/** One server right now: its status, the end of its log, and who is watching. Every method is safe to call at any time. */
final class LiveServer {

    private static final int REMEMBERED_LINES = 1000;

    private final Set<ServerWatcher> watchers;
    private final Set<ServerWatcher> consoleWatchers = new LinkedHashSet<>();
    private final Deque<LogLine> log = new ArrayDeque<>();
    private final Set<String> players = new LinkedHashSet<>();

    private Server server;
    private ServerStatus status;
    private int maxPlayers;
    private boolean restarting;
    private boolean wasOnline;
    private boolean crashed;
    private boolean outOfMemory;

    /** @param watchers everyone who hears about all servers. The set is shared between them and can change */
    LiveServer(Server server, ServerState state, Set<ServerWatcher> watchers) {
        this.server = server;
        this.status = ServerStatus.of(state);
        this.watchers = watchers;
    }

    synchronized ServerNow now() {
        return new ServerNow(server, status);
    }

    synchronized Server server() {
        return server;
    }

    synchronized Server update(UnaryOperator<Server> change) {
        server = change.apply(server);
        publish();
        return server;
    }

    synchronized void become(ServerStatus next) {
        if (!status.equals(next)) {
            status = next;
            publish();
        }
    }

    /** Changes the state only if it is one of the given ones, so that two people cannot start the same thing twice. */
    synchronized boolean changeFrom(Set<ServerState> expected, ServerState next) {
        if (!expected.contains(status.state())) {
            return false;
        }
        become(ServerStatus.of(next));
        return true;
    }

    synchronized boolean stopToRestart() {
        restarting = changeFrom(Set.of(ServerState.ONLINE), ServerState.STOPPING);
        return restarting;
    }

    synchronized boolean isRestarting() {
        return restarting;
    }

    synchronized boolean isSomeonePlaying() {
        return !players.isEmpty();
    }

    /** A new run begins, with an empty log. */
    synchronized void started(int maxPlayers) {
        this.maxPlayers = maxPlayers;
        players.clear();
        wasOnline = false;
        crashed = false;
        outOfMemory = false;
        log.clear();
        consoleWatchers.forEach(watcher -> watcher.console(List.of()));
    }

    synchronized void print(Instant at, String printed) {
        LogLine line = LogReader.read(at, printed);
        remember(line);
        crashed |= LogReader.isCrash(line);
        outOfMemory |= LogReader.isOutOfMemory(line);

        LogReader.whoJoined(line).ifPresent(players::add);
        LogReader.whoLeft(line).ifPresent(players::remove);
        players.addAll(LogReader.whoIsListed(line));
        boolean online = status.state() == ServerState.ONLINE
                || status.state() == ServerState.STARTING && (LogReader.isOnline(line) || !players.isEmpty());
        if (online) {
            wasOnline = true;
            become(ServerStatus.online(List.copyOf(players), maxPlayers));
        }
    }

    /** Adds a line to the log without drawing any conclusion from it. */
    synchronized void remember(LogLine line) {
        if (log.size() == REMEMBERED_LINES) {
            log.removeFirst();
        }
        log.addLast(line);
        consoleWatchers.forEach(watcher -> watcher.line(line));
    }

    void typed(Instant at, String command) {
        remember(new LogLine(at, Kind.COMMAND, command));
    }

    synchronized ServerState ended(RunEnd end) {
        players.clear();
        boolean expected = status.state() == ServerState.STOPPING
                // Somebody typed "stop" into the console or into the chat.
                || end == RunEnd.FINISHED && wasOnline && !crashed;
        if (restarting) {
            restarting = false;
            become(ServerStatus.of(ServerState.PREPARING));
        } else if (expected) {
            become(ServerStatus.of(ServerState.OFF));
        } else if (end == RunEnd.OUT_OF_MEMORY || outOfMemory) {
            become(ServerStatus.failed(ErrorCode.SERVER_OUT_OF_MEMORY));
        } else {
            become(ServerStatus.failed(ErrorCode.SERVER_CRASHED));
        }
        return status.state();
    }

    synchronized void failed(ErrorCode problem) {
        players.clear();
        restarting = false;
        become(ServerStatus.failed(problem));
    }

    synchronized void tell(ServerWatcher watcher) {
        watcher.changed(now());
    }

    synchronized void watchConsole(ServerWatcher watcher) {
        watcher.console(List.copyOf(log));
        consoleWatchers.add(watcher);
    }

    synchronized void leaveConsole(ServerWatcher watcher) {
        consoleWatchers.remove(watcher);
    }

    private void publish() {
        watchers.forEach(watcher -> watcher.changed(now()));
    }
}
