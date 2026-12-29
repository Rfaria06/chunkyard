package chunkyard.core.server;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;

import chunkyard.core.ErrorCode;
import chunkyard.core.server.LogLine.Kind;
import chunkyard.core.server.port.ServerRuntime.RunEnd;

/** One server right now: its status, the end of its log, and who is watching. Every method is safe to call at any time. */
final class LiveServer {

    private static final int REMEMBERED_LINES = 1000;
    private static final int CRASHES_IN_A_ROW = 3;
    private static final Duration ROW = Duration.ofHours(1);

    private final Set<ServerWatcher> watchers;
    private final Set<ServerWatcher> consoleWatchers = new LinkedHashSet<>();
    private final Deque<LogLine> log = new ArrayDeque<>();
    private final Set<String> players = new LinkedHashSet<>();
    private final Lock files = new ReentrantLock();

    private Server server;
    private ServerStatus status;
    private int maxPlayers;
    /** What it becomes once it has stopped. */
    private ServerState afterStop = ServerState.OFF;
    private int saves;
    private boolean wasOnline;
    private boolean crashed;
    private boolean outOfMemory;
    /** When it ended on its own while people could play, as far as that still counts. */
    private final Deque<Instant> crashes = new ArrayDeque<>();
    private boolean keepLog;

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
            notifyAll();
            publish();
        }
    }

    /** Held by whoever needs the files of the server to stand still, or is about to change them. */
    Lock files() {
        return files;
    }

    /** Returns whether it was in one of these states before the patience ran out. */
    synchronized boolean await(Set<ServerState> states, Duration patience) throws InterruptedException {
        return await(() -> states.contains(status.state()), patience);
    }

    /** Returns whether it has saved more often than before. It cannot anymore once it has ended. */
    synchronized boolean awaitSave(int before, Duration patience) throws InterruptedException {
        await(() -> saves > before || !isUp(), patience);
        return saves > before;
    }

    private boolean await(BooleanSupplier condition, Duration patience) throws InterruptedException {
        long end = System.nanoTime() + patience.toNanos();
        while (!condition.getAsBoolean()) {
            long left = end - System.nanoTime();
            if (left <= 0) {
                return false;
            }
            TimeUnit.NANOSECONDS.timedWait(this, left);
        }
        return true;
    }

    synchronized int saves() {
        return saves;
    }

    /** Whether it listens to its console. */
    synchronized boolean isUp() {
        return status.state() == ServerState.ONLINE || status.state() == ServerState.STOPPING;
    }

    /** Changes the state only if it is one of the given ones, so that two people cannot start the same thing twice. */
    synchronized boolean changeFrom(Set<ServerState> expected, ServerState next) {
        if (!expected.contains(status.state())) {
            return false;
        }
        become(ServerStatus.of(next));
        return true;
    }

    /** Returns false if it is not online, and then nothing changes. */
    synchronized boolean stopToBecome(ServerState next) {
        if (!changeFrom(Set.of(ServerState.ONLINE), ServerState.STOPPING)) {
            return false;
        }
        afterStop = next;
        return true;
    }

    /** Whether it only stops to be started again. */
    synchronized boolean comesBack() {
        return afterStop != ServerState.OFF;
    }

    synchronized boolean isSomeonePlaying() {
        return !players.isEmpty();
    }

    /** A new run begins, with an empty log. After a crash the old one stays, because it says what happened. */
    synchronized void started(int maxPlayers) {
        this.maxPlayers = maxPlayers;
        players.clear();
        wasOnline = false;
        crashed = false;
        outOfMemory = false;
        if (!keepLog) {
            log.clear();
            consoleWatchers.forEach(watcher -> watcher.console(List.of()));
        }
        keepLog = false;
    }

    synchronized void print(Instant at, String printed) {
        LogLine line = LogReader.read(at, printed);
        remember(line);
        crashed |= LogReader.isCrash(line);
        outOfMemory |= LogReader.isOutOfMemory(line);

        if (LogReader.isSaved(line)) {
            saves++;
            notifyAll();
        }

        boolean played = LogReader.whoJoined(line).map(players::add).isPresent()
                | LogReader.whoLeft(line).map(players::remove).isPresent()
                | players.addAll(LogReader.whoIsListed(line));
        if (played) {
            server = server.playedAt(at);
        }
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

    /** Becomes {@code PREPARING} if it has to be started again, be it for a restart or after a crash. */
    synchronized ServerState ended(RunEnd end, Instant at) {
        if (!players.isEmpty() && !log.isEmpty()) {
            server = server.playedAt(log.getLast().at());
        }
        players.clear();
        boolean expected = status.state() == ServerState.STOPPING
                // Somebody typed "stop" into the console or into the chat.
                || end == RunEnd.FINISHED && wasOnline && !crashed;
        if (comesBack()) {
            ServerState next = afterStop;
            afterStop = ServerState.OFF;
            become(ServerStatus.of(next));
        } else if (expected) {
            become(ServerStatus.of(ServerState.OFF));
        } else if (wasOnline && !isCrashingAgainAndAgain(at)) {
            keepLog = true;
            become(ServerStatus.of(ServerState.PREPARING));
        } else if (end == RunEnd.OUT_OF_MEMORY || outOfMemory) {
            become(ServerStatus.failed(ErrorCode.SERVER_OUT_OF_MEMORY));
        } else {
            become(ServerStatus.failed(ErrorCode.SERVER_CRASHED));
        }
        return status.state();
    }

    private boolean isCrashingAgainAndAgain(Instant now) {
        crashes.removeIf(crash -> crash.plus(ROW).isBefore(now));
        crashes.add(now);
        if (crashes.size() < CRASHES_IN_A_ROW) {
            return false;
        }
        // Whoever starts it by hand has probably changed something.
        crashes.clear();
        return true;
    }

    synchronized void failed(ErrorCode problem) {
        players.clear();
        afterStop = ServerState.OFF;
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
