package chunkyard.core.server;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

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
    private boolean paused;
    private Optional<Instant> lastComplaint = Optional.empty();
    private Optional<Health> health = Optional.empty();
    private final DayBook dayBook = new DayBook();
    private boolean crashed;
    private boolean outOfMemory;
    private boolean wrongMods;
    /** How often it was started, to tell one run from the next. */
    private int run;
    /** How many lines at the end of the log are from this run. */
    private int linesOfRun;
    /** By file or name, with the reason if the server said one. */
    private final Map<String, String> notLoaded = new LinkedHashMap<>();
    /** What the reason in the next line would be about. */
    private Optional<String> lastNotLoaded = Optional.empty();
    /** When it ended on its own while people could play, as far as that still counts. */
    private final Deque<Instant> crashes = new ArrayDeque<>();
    private boolean keepLog;
    /** Somebody gave it another amount of memory while it was running. */
    private boolean memoryWaiting;
    /** What Chunkyard has asked the server. The answers are not for the people who watch the console. */
    private Question question;

    /** @param watchers everyone who hears about all servers. The set is shared between them and can change */
    LiveServer(Server server, ServerState state, Set<ServerWatcher> watchers) {
        this.server = server;
        this.status = ServerStatus.of(state);
        this.watchers = watchers;
    }

    synchronized ServerNow now() {
        return new ServerNow(server, status, status.state() == ServerState.ONLINE ? health : Optional.empty());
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

    synchronized Set<String> players() {
        return Set.copyOf(players);
    }

    /**
     * Collects the lines that answer a question. Only one question at a time, as an answer does not say what for.
     *
     * @param ask types the question
     * @return fewer than expected if the patience ran out
     */
    List<String> ask(Runnable ask, Pattern answer, int expected, Duration patience) throws InterruptedException {
        Question mine = new Question(answer, new ArrayList<>());
        synchronized (this) {
            if (!await(() -> question == null, patience)) {
                return List.of();
            }
            question = mine;
        }
        try {
            ask.run();
            synchronized (this) {
                await(() -> mine.answers().size() >= expected || !isUp(), patience);
                return List.copyOf(mine.answers());
            }
        } finally {
            synchronized (this) {
                question = null;
                notifyAll();
            }
        }
    }

    /** A new run begins, with an empty log. After a crash the old one stays, because it says what happened. */
    synchronized void started(int maxPlayers) {
        this.maxPlayers = maxPlayers;
        run++;
        linesOfRun = 0;
        players.clear();
        wasOnline = false;
        paused = false;
        lastComplaint = Optional.empty();
        health = Optional.empty();
        crashed = false;
        outOfMemory = false;
        wrongMods = false;
        notLoaded.clear();
        if (!keepLog) {
            log.clear();
            consoleWatchers.forEach(watcher -> watcher.console(List.of()));
        }
        keepLog = false;
        memoryWaiting = false;
    }

    synchronized void giveMemory(int memory) {
        memoryWaiting = status.state() != ServerState.OFF && status.state() != ServerState.FAILED;
        update(server -> server.withMemory(memory));
    }

    /** Somebody changed how many people can play while it was running. */
    synchronized void allowPlayers(int most) {
        maxPlayers = most;
        if (status.state() == ServerState.ONLINE) {
            become(ServerStatus.online(List.copyOf(players), most, paused));
        }
    }

    synchronized boolean isMemoryWaiting() {
        return memoryWaiting;
    }

    synchronized void print(Instant at, String printed) {
        LogLine line = LogReader.read(at, printed);
        if (question != null && line.kind() == Kind.NORMAL && question.answer().matcher(line.text()).matches()) {
            question.answers().add(line.text());
            notifyAll();
            return;
        }
        remember(line);
        crashed |= LogReader.isCrash(line);
        outOfMemory |= LogReader.isOutOfMemory(line);
        wrongMods |= LogReader.isAboutWrongMods(line);
        lastNotLoaded.ifPresent(what -> LogReader.reason(line).ifPresent(reason -> notLoaded.put(what, reason)));
        lastNotLoaded = LogReader.whatDidNotLoad(line);
        lastNotLoaded.ifPresent(what -> notLoaded.putIfAbsent(what, ""));
        if (LogReader.isBehind(line)) {
            lastComplaint = Optional.of(at);
        }

        if (LogReader.isSaved(line)) {
            saves++;
            notifyAll();
        }

        boolean wasPlayed = !players.isEmpty();
        boolean played = LogReader.whoJoined(line).map(players::add).isPresent()
                | LogReader.whoLeft(line).map(players::remove).isPresent()
                | players.addAll(LogReader.whoIsListed(line));
        if (played) {
            server = server.playedAt(at, wasPlayed);
            dayBook.playing(at, players.size());
        }
        paused = LogReader.isPaused(line) || paused && players.isEmpty() && !LogReader.isAwake(line);
        boolean online = status.state() == ServerState.ONLINE
                || status.state() == ServerState.STARTING && (LogReader.isOnline(line) || !players.isEmpty());
        if (online) {
            wasOnline = true;
            become(ServerStatus.online(List.copyOf(players), maxPlayers, paused));
        }
    }

    /** When this run has last said that it cannot keep up. */
    synchronized Optional<Instant> lastComplaint() {
        return lastComplaint;
    }

    /** @param run what was measured. It can have ended since */
    synchronized void runs(int run, Health measured, Instant at) {
        if (this.run == run && status.state() == ServerState.ONLINE) {
            dayBook.measured(at, measured);
            if (!health.equals(Optional.of(measured))) {
                health = Optional.of(measured);
                publish();
            }
        }
    }

    synchronized ServerDay day(Instant now) {
        return dayBook.until(now);
    }

    /** Whether it has said that it cannot start. It should end on its own then. */
    synchronized boolean isLost() {
        return (crashed || wrongMods) && !wasOnline;
    }

    synchronized int run() {
        return run;
    }

    /** Returns whether this run has ended before the patience ran out. */
    synchronized boolean awaitEnd(int run, Duration patience) throws InterruptedException {
        return await(() -> this.run != run || status.state() != ServerState.STARTING, patience);
    }

    /** Whether anybody could join since it was started. */
    synchronized boolean wasOnline() {
        return wasOnline;
    }

    synchronized Map<String, String> notLoaded() {
        return new LinkedHashMap<>(notLoaded);
    }

    /** Without what was printed before it was started again. */
    synchronized List<LogLine> logOfRun() {
        return log.stream().skip(log.size() - linesOfRun).toList();
    }

    /** Adds a line to the log without drawing any conclusion from it. */
    synchronized void remember(LogLine line) {
        if (LogReader.isAboutChunkyard(line)) {
            return;
        }
        if (log.size() == REMEMBERED_LINES) {
            log.removeFirst();
        }
        log.addLast(line);
        linesOfRun = Math.min(linesOfRun + 1, REMEMBERED_LINES);
        consoleWatchers.forEach(watcher -> watcher.line(line));
    }

    void typed(Instant at, String command) {
        remember(new LogLine(at, Kind.COMMAND, command));
    }

    /**
     * Becomes {@code PREPARING} if it has to be started again, be it for a restart or after a crash.
     *
     * @param tryAgain whether it can also start again if it never got as far as being online
     */
    synchronized ServerState ended(RunEnd end, Instant at, boolean tryAgain) {
        if (!players.isEmpty() && !log.isEmpty()) {
            server = server.playedAt(log.getLast().at(), true);
            dayBook.playing(log.getLast().at(), 0);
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
        } else if (wasOnline ? !isCrashingAgainAndAgain(at) : tryAgain) {
            keepLog = true;
            become(ServerStatus.of(ServerState.PREPARING));
        } else if (end == RunEnd.OUT_OF_MEMORY && !crashed || outOfMemory) {
            become(ServerStatus.failed(ErrorCode.SERVER_OUT_OF_MEMORY));
        } else if (wrongMods) {
            become(ServerStatus.failed(ErrorCode.MODS_KEEP_IT_DOWN));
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

    private record Question(Pattern answer, List<String> answers) {
    }

    private void publish() {
        watchers.forEach(watcher -> watcher.changed(now()));
    }
}
