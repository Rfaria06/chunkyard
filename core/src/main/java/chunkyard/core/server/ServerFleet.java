package chunkyard.core.server;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.text.MessageFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.account.AccountId;
import chunkyard.core.server.ServerPrograms.Installation;
import chunkyard.core.server.ServerStatus.Step;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime;
import chunkyard.core.server.port.ServerRuntime.Launch;
import chunkyard.core.server.port.ServerRuntime.RunEnd;
import chunkyard.core.server.port.Servers;

/**
 * Keeps every server in the state people want it to be in. It checks no permissions, so it is only for the use
 * cases, which do.
 *
 * <p>Each running server has one thread of its own, which prepares and starts it and then reads its output until
 * it ends. The servers do not depend on that thread: when Chunkyard stops they go on, and {@link #resume} finds
 * them again.
 */
public final class ServerFleet {

    private static final Logger LOG = System.getLogger(ServerFleet.class.getName());
    private static final ResourceBundle CHAT = ResourceBundle.getBundle("chunkyard.core.server.chat", Locale.ROOT);

    private static final Set<ServerState> NOT_RUNNING = Set.of(ServerState.OFF, ServerState.FAILED);
    private static final Set<ServerState> RUNNING = Set.of(ServerState.STARTING, ServerState.ONLINE);
    /** It is busy with something that nobody can interrupt. */
    private static final Set<ServerState> OCCUPIED = Set.of(ServerState.GOING_BACK, ServerState.LEAVING);
    private static final Set<ServerState> SETTLED = Set.of(ServerState.OFF, ServerState.FAILED, ServerState.ONLINE);

    private static final int LAST_PORT = 65535;
    private static final int OTHER_PORTS_TO_TRY = 20;
    private static final int WARNING_SECONDS = 10;
    /** Saving a large world can take a while. */
    private static final int SECONDS_TO_SAVE = 180;
    /** Long enough to download Minecraft and to create a new world. */
    private static final int SECONDS_TO_SETTLE = 900;
    private static final int TRIES_TO_SAVE_AGAIN = 5;
    private static final int SECONDS_TO_START = 60;
    private static final int SECONDS_TO_ANSWER = 10;
    /** After a server has said that it cannot start. */
    private static final int SECONDS_TO_END = 15;
    /** How much of what an installer says is worth reading if it fails. */
    private static final int LAST_WORDS = 40;
    private static final int TRIES_A_SECOND = 10;
    private static final Duration LAST_CHANCE = Duration.ofSeconds(30);

    private final Servers servers;
    private final ServerRuntime runtime;
    private final ServerSetup setup;
    private final StartChanges changes;
    private final Executor threads;
    private final InstantSource clock;
    private final Duration second;

    /** Oldest first. */
    private final Map<ServerId, LiveServer> fleet = new LinkedHashMap<>();
    private final Set<ServerWatcher> watchers = new CopyOnWriteArraySet<>();
    private final List<ServerEvents> listeners = new CopyOnWriteArrayList<>();

    /** @param threads has to run every task on a thread of its own, as most of them take as long as a server runs */
    public ServerFleet(Servers servers, ServerRuntime runtime, ServerFolders folders, ServerProperties properties,
            ServerPrograms programs, StartChanges changes, Executor threads, InstantSource clock) {
        this(servers, runtime, folders, properties, programs, changes, threads, clock, Duration.ofSeconds(1));
    }

    ServerFleet(Servers servers, ServerRuntime runtime, ServerFolders folders, ServerProperties properties,
            ServerPrograms programs, StartChanges changes, Executor threads, InstantSource clock, Duration second) {
        this.servers = servers;
        this.runtime = runtime;
        this.setup = new ServerSetup(programs, folders, properties);
        this.changes = changes;
        this.threads = threads;
        this.clock = clock;
        this.second = second;
    }

    /** Has to be called before {@link #resume}. */
    public void listen(ServerEvents listener) {
        listeners.add(listener);
    }

    /**
     * Has to be called once when Chunkyard starts. Servers that should be running and are not are started again.
     *
     * @param halfway the servers whose files may only be replaced in part, because Chunkyard went down meanwhile.
     *                They wait for {@link #whileDown}
     */
    public void resume(Set<ServerId> halfway) {
        for (Server server : servers.all()) {
            LiveServer live = new LiveServer(server, server.wanted() ? ServerState.STARTING : ServerState.OFF, watchers);
            synchronized (this) {
                fleet.put(server.id(), live);
            }
            inBackground(live, () -> resume(live, halfway.contains(server.id())));
        }
    }

    private void resume(LiveServer live, boolean halfway) throws InterruptedException {
        ServerId id = live.server().id();
        if (halfway && !runtime.isRunning(id)) {
            live.failed(ErrorCode.STOPPED_HALFWAY);
        } else if (live.server().wanted()) {
            bringUp(live);
        } else if (runtime.isRunning(id)) {
            // Chunkyard went down while the server was being stopped.
            live.become(ServerStatus.of(ServerState.STOPPING));
            inBackground(live, () -> end(live));
            read(live);
        } else {
            runtime.follow(id, (at, printed) -> live.remember(LogReader.read(at, printed)));
        }
    }

    public synchronized List<ServerNow> all() {
        return fleet.values().stream().map(LiveServer::now).toList();
    }

    /** @throws ChunkyardException with {@code SERVER_NOT_FOUND} */
    public ServerNow now(ServerId id) {
        return get(id).now();
    }

    /** @param withPort makes the server once a free port is known */
    synchronized ServerNow add(IntFunction<Server> withPort, AccountId createdBy, Instant licenceAcceptedAt) {
        Server server = withPort.apply(freePort(Launch.MINECRAFT_PORT));
        servers.add(server, createdBy, licenceAcceptedAt);
        LiveServer live = new LiveServer(server, ServerState.OFF, watchers);
        fleet.put(server.id(), live);
        if (server.wanted()) {
            return start(server.id());
        }
        live.update(known -> known);
        return live.now();
    }

    /** Whether the server is there and not in the archive. */
    public synchronized boolean has(ServerId id) {
        return fleet.containsKey(id);
    }

    /** Takes in a server from the archive, whose files are in place again. It stays off until somebody starts it. */
    public synchronized void takeIn(Server archived) {
        boolean taken = fleet.values().stream().anyMatch(live -> live.server().port() == archived.port());
        Server server = archived.wanted(false).onPort(taken ? freePort(Launch.MINECRAFT_PORT) : archived.port());
        servers.bringBack(server.id(), server.port());
        LiveServer live = new LiveServer(server, ServerState.OFF, watchers);
        fleet.put(server.id(), live);
        live.update(known -> known);
        inBackground(live, () -> {
            // If only the database was lost, it may have gone on all the time.
            if (runtime.isRunning(server.id())) {
                resume(live, false);
            }
        });
    }

    public ServerNow start(ServerId id) {
        LiveServer live = get(id);
        ServerState before = live.now().status().state();
        if (!startIfOff(live) && (before == ServerState.STOPPING || OCCUPIED.contains(before))) {
            throw new ChunkyardException(ErrorCode.SERVER_BUSY);
        }
        return live.now();
    }

    private boolean startIfOff(LiveServer live) {
        if (!live.changeFrom(NOT_RUNNING, ServerState.PREPARING)) {
            return false;
        }
        inBackground(live, () -> {
            want(live, true);
            bringUp(live);
        });
        return true;
    }

    ServerNow stop(ServerId id) {
        LiveServer live = get(id);
        if (live.changeFrom(RUNNING, ServerState.STOPPING)) {
            inBackground(live, () -> {
                want(live, false);
                warnAndStop(live, "stops");
            });
        } else if (live.now().status().state() == ServerState.PREPARING
                || OCCUPIED.contains(live.now().status().state()) || live.comesBack()) {
            throw new ChunkyardException(ErrorCode.SERVER_BUSY);
        }
        return live.now();
    }

    ServerNow restart(ServerId id) {
        return restart(id, "restarts");
    }

    /** Ends one world and begins with another. */
    public ServerNow restartWithOtherWorld(ServerId id) {
        return restart(id, "changesWorld");
    }

    /**
     * Starts the server, or starts it again, so that {@link StartChanges} can give it another version of Minecraft.
     *
     * @throws ChunkyardException with {@code SERVER_BUSY} if it is doing something else. Then it is not started
     */
    public ServerNow restartForVersion(ServerId id, String version) {
        LiveServer live = get(id);
        return startIfOff(live) ? live.now() : restart(id, "changesVersion", version);
    }

    /** The same for another version of its modpack. */
    public ServerNow restartForModpack(ServerId id, String number) {
        LiveServer live = get(id);
        return startIfOff(live) ? live.now() : restart(id, "changesModpack", number);
    }

    /** @param about what the warning needs to know besides the seconds */
    private ServerNow restart(ServerId id, String warning, String... about) {
        LiveServer live = get(id);
        if (!live.stopToBecome(ServerState.PREPARING)) {
            throw new ChunkyardException(
                    NOT_RUNNING.contains(live.now().status().state()) ? ErrorCode.SERVER_NOT_ONLINE : ErrorCode.SERVER_BUSY);
        }
        inBackground(live, () -> warnAndStop(live, warning, about));
        return live.now();
    }

    void type(ServerId id, String command) {
        LiveServer live = get(id);
        if (!RUNNING.contains(live.now().status().state())) {
            throw new ChunkyardException(ErrorCode.SERVER_NOT_ONLINE);
        }
        live.typed(clock.instant(), command);
        runtime.type(id, command);
    }

    /** Whether it runs, or is about to stop or to start. Then it holds its lists and settings in its memory. */
    public boolean isRunning(ServerId id) {
        return !Set.of(ServerState.OFF, ServerState.FAILED, ServerState.PREPARING)
                .contains(get(id).now().status().state());
    }

    /**
     * Waits for a server that is just starting, and returns whether it is online. It can then be asked and told.
     *
     * @throws ChunkyardException with {@code SERVER_BUSY} if it is stopping or takes too long
     */
    public boolean awaitOnline(ServerId id) {
        LiveServer live = get(id);
        try {
            if (live.now().status().state() == ServerState.STARTING) {
                live.await(SETTLED, second.multipliedBy(SECONDS_TO_START));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (live.now().status().state() == ServerState.ONLINE) {
            return true;
        }
        if (isRunning(id)) {
            throw new ChunkyardException(ErrorCode.SERVER_BUSY);
        }
        return false;
    }

    /** Types something for a person who did not type it themselves. */
    public void tell(ServerId id, String command) {
        typeForMinecraft(get(id), command);
    }

    /** Plugins like to replace commands such as "list" with their own, which answer something else. */
    private void typeForMinecraft(LiveServer live, String command) {
        runtime.type(live.server().id(),
                live.server().kind() == ServerKind.PAPER ? "minecraft:" + command : command);
    }

    /**
     * Asks the server something and returns its answers, which the people who watch the console do not see.
     *
     * @param answer what every answer looks like. Each question has to have exactly one
     * @throws ChunkyardException with {@code SERVER_NOT_ANSWERING} if one is missing
     */
    public List<String> ask(ServerId id, List<String> questions, Pattern answer) {
        try {
            LiveServer live = get(id);
            List<String> answers = live.ask(() -> typeForMinecraft(live, String.join(
                    live.server().kind() == ServerKind.PAPER ? "\nminecraft:" : "\n", questions)), answer,
                    questions.size(), second.multipliedBy(SECONDS_TO_ANSWER));
            if (answers.size() < questions.size()) {
                throw new ChunkyardException(ErrorCode.SERVER_NOT_ANSWERING);
            }
            return answers;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ChunkyardException(ErrorCode.SERVER_NOT_ANSWERING, e);
        }
    }

    /** Waits a moment until something the server was told has happened, and returns whether it has. */
    public boolean await(BooleanSupplier happened) {
        try {
            for (int tries = 0; tries < SECONDS_TO_ANSWER * TRIES_A_SECOND; tries++) {
                if (happened.getAsBoolean()) {
                    return true;
                }
                Thread.sleep(second.dividedBy(TRIES_A_SECOND));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return happened.getAsBoolean();
    }

    /** Which time it runs, as everything that is measured starts anew with the next one. */
    int run(ServerId id) {
        return get(id).run();
    }

    Optional<Instant> lastComplaint(ServerId id) {
        return get(id).lastComplaint();
    }

    void report(ServerId id, int run, Health health, Instant at) {
        get(id).runs(run, health, at);
    }

    ServerDay day(ServerId id) {
        return get(id).day(clock.instant());
    }

    public void rename(ServerId id, String name) {
        servers.setName(id, name);
        get(id).update(server -> server.named(name));
    }

    /** Whether it may also get versions that are not finished yet. */
    public void dare(ServerId id, boolean daring) {
        servers.setDaring(id, daring);
        get(id).update(server -> server.daring(daring));
    }

    ServerNow renewJoinKey(ServerId id) {
        LiveServer live = get(id);
        JoinKey key = JoinKey.random();
        servers.setJoinKey(id, key);
        live.update(server -> server.withJoinKey(key));
        return live.now();
    }

    /** Counts from the next start. */
    public void giveMemory(ServerId id, int memory) {
        servers.setMemory(id, memory);
        get(id).giveMemory(memory);
    }

    /** After a change that the running server follows, because its status says how many people can play. */
    public void followSettings(ServerId id) {
        LiveServer live = get(id);
        live.allowPlayers(setup.maxPlayers(live.server()));
    }

    /** Which plugins the running server goes on without, by file or name, and the reasons as far as it said any. */
    public Map<String, String> notLoaded(ServerId id) {
        return get(id).notLoaded();
    }

    /** Whether the server still runs with the memory it had before. */
    public boolean isMemoryWaiting(ServerId id) {
        return get(id).isMemoryWaiting();
    }

    /**
     * Runs the work while no file of the server changes, except for what a player who leaves right now had in their
     * pockets. A server that is online stays online and saves its world later, and one that is busy is waited for.
     */
    public <T> T whileFilesStandStill(ServerId id, FileWork<T> work) throws InterruptedException {
        LiveServer live = get(id);
        while (true) {
            if (!live.await(SETTLED, second.multipliedBy(SECONDS_TO_SETTLE))) {
                throw new ChunkyardException(ErrorCode.SERVER_BUSY);
            }
            live.files().lockInterruptibly();
            try {
                ServerState state = live.now().status().state();
                if (NOT_RUNNING.contains(state)) {
                    requireNotRunning(id);
                    return work.run();
                }
                if (state == ServerState.ONLINE) {
                    try {
                        if (pauseSaving(live)) {
                            return work.run();
                        }
                    } finally {
                        goOnSaving(live);
                    }
                }
            } finally {
                live.files().unlock();
            }
            // Meanwhile it was started, or it ended before it could save.
        }
    }

    /** Returns false if the server ended before it had saved everything. */
    private boolean pauseSaving(LiveServer live) throws InterruptedException {
        int saves = live.saves();
        typeForMinecraft(live, "save-off");
        typeForMinecraft(live, "save-all flush");
        if (live.awaitSave(saves, second.multipliedBy(SECONDS_TO_SAVE))) {
            return true;
        }
        if (live.isUp()) {
            throw new ChunkyardException(ErrorCode.SERVER_NOT_SAVING);
        }
        return false;
    }

    /** Also done when Chunkyard goes down, because the server would otherwise not save again until it is stopped. */
    private void goOnSaving(LiveServer live) {
        boolean interrupted = Thread.interrupted();
        for (int tries = 1; live.isUp(); tries++) {
            try {
                typeForMinecraft(live, "save-on");
                break;
            } catch (ChunkyardException e) {
                interrupted |= Thread.interrupted();
                if (tries == TRIES_TO_SAVE_AGAIN) {
                    LOG.log(Level.ERROR, "The server " + live.server().name() + " does not save its world on its own "
                            + "until somebody types save-on into its console", e);
                    break;
                }
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Takes the server down for the work, which replaces its files, and then starts it again if it should be running.
     * Whoever is playing gets a countdown first.
     *
     * @param work returns the server as it is afterwards, as it can have another version of Minecraft
     */
    public void whileDown(ServerId id, FileWork<Server> work) throws InterruptedException {
        LiveServer live = get(id);
        takeDown(live, ServerState.GOING_BACK, "goesBack", () -> {
            adopt(live, work.run());
            changes.forget(id);
        });
    }

    /**
     * Takes the server down for the work and out of the fleet right after it. Only if the work fails, the server comes back.
     * Whoever is playing gets a countdown first.
     */
    public void letGo(ServerId id, FileWork<?> work) throws InterruptedException {
        LiveServer live = get(id);
        takeDown(live, ServerState.LEAVING, "leaves", () -> {
            work.run();
            synchronized (this) {
                fleet.remove(id);
            }
            watchers.forEach(watcher -> watcher.gone(id));
        });
    }

    private void takeDown(LiveServer live, ServerState state, String warning, Work work) throws InterruptedException {
        ServerId id = live.server().id();
        if (!live.await(SETTLED, second.multipliedBy(SECONDS_TO_SETTLE))) {
            throw new ChunkyardException(ErrorCode.SERVER_BUSY);
        }
        if (live.stopToBecome(state)) {
            warnAndStop(live, warning);
            live.await(Set.of(state, ServerState.FAILED), LAST_CHANCE);
        } else {
            live.changeFrom(NOT_RUNNING, state);
        }
        if (live.now().status().state() != state) {
            throw new ChunkyardException(ErrorCode.SERVER_BUSY);
        }
        live.files().lockInterruptibly();
        try {
            requireNotRunning(id);
            work.run();
        } catch (ChunkyardException e) {
            if (e.code() == ErrorCode.STOPPED_HALFWAY) {
                live.failed(e.code());
            }
            throw e;
        } finally {
            live.files().unlock();
            if (!Thread.currentThread().isInterrupted() && has(id)) {
                comeBack(live, state);
            }
        }
    }

    /** Its files belong to this version of Minecraft now. */
    private void adopt(LiveServer live, Server changed) {
        Server now = live.server();
        if (!changed.version().equals(now.version()) || changed.java() != now.java() || changed.kind() != now.kind()) {
            servers.setVersion(now.id(), changed.kind(), changed.version(), changed.java());
            live.update(server -> server.madeOf(changed.kind(), changed.version(), changed.java()));
        }
    }

    private void comeBack(LiveServer live, ServerState from) {
        if (!live.server().wanted()) {
            live.changeFrom(Set.of(from), ServerState.OFF);
        } else if (live.changeFrom(Set.of(from), ServerState.PREPARING)) {
            inBackground(live, () -> bringUp(live));
        }
    }

    /** A server that Chunkyard lost sight of can still be running, and then its files change at any moment. */
    private void requireNotRunning(ServerId id) {
        if (runtime.isRunning(id)) {
            throw new ChunkyardException(ErrorCode.SERVER_BUSY);
        }
    }

    /** The watcher hears about every server at once, and then about every change until it is run off the list. */
    Runnable watch(ServerWatcher watcher, Optional<ServerId> console) {
        Optional<LiveServer> watched = console.map(this::get);
        watchers.add(watcher);
        List<LiveServer> known;
        synchronized (this) {
            known = List.copyOf(fleet.values());
        }
        known.forEach(live -> live.tell(watcher));
        watched.ifPresent(live -> live.watchConsole(watcher));
        return () -> {
            watchers.remove(watcher);
            watched.ifPresent(live -> live.leaveConsole(watcher));
        };
    }

    private synchronized LiveServer get(ServerId id) {
        LiveServer live = fleet.get(id);
        if (live == null) {
            throw new ChunkyardException(ErrorCode.SERVER_NOT_FOUND);
        }
        return live;
    }

    private void bringUp(LiveServer live) throws InterruptedException {
        ServerId id = live.server().id();
        if (runtime.isRunning(id)) {
            // It went on while Chunkyard was away. Its log can be too long to still hold the line that says it is
            // online, but it always answers this.
            live.started(setup.maxPlayers(live.server()));
            live.become(ServerStatus.of(ServerState.STARTING));
            // In case Chunkyard went down in the middle of a backup.
            typeForMinecraft(live, "save-on");
            typeForMinecraft(live, "list");
        } else {
            launch(live);
        }
        read(live);
    }

    /** Reads what the server prints until it has ended, and starts it again after a restart or a crash. */
    private void read(LiveServer live) throws InterruptedException {
        while (true) {
            RunEnd end = runtime.follow(live.server().id(), (at, printed) -> print(live, at, printed));
            Server before = live.server();
            Set<String> playing = live.players();
            boolean comesBack = live.comesBack();
            boolean tryAgain = !live.wasOnline() && live.now().status().state() == ServerState.STARTING
                    && changes.failed(before, live.logOfRun());
            ServerState state = live.ended(end, clock.instant(), tryAgain);
            rememberWhoPlayed(live, before, playing, live.server().lastPlayed());
            if (state == ServerState.FAILED || state == ServerState.PREPARING && !comesBack && !tryAgain) {
                tellOfFailure(live, live.now().status().problem().orElse(ErrorCode.SERVER_CRASHED));
            }
            if (state == ServerState.OFF && live.server().wanted()) {
                want(live, false);
            }
            if (state != ServerState.PREPARING) {
                return;
            }
            if (tryAgain) {
                withFiles(live, () -> adopt(live, changes.takeBack(live.server(), progressOf(live))));
            }
            launch(live);
        }
    }

    private void print(LiveServer live, Instant at, String printed) {
        Server before = live.server();
        Set<String> playing = live.players();
        boolean wasOnline = live.now().status().state() == ServerState.ONLINE;
        boolean wasLost = live.isLost();
        live.print(at, printed);
        if (!wasLost && live.isLost()) {
            int run = live.run();
            inBackground(live, () -> endIfItHangs(live, run));
        }
        rememberWhoPlayed(live, before, playing, Optional.of(at));
        if (!wasOnline && live.now().status().state() == ServerState.ONLINE) {
            // Before anything else can happen, because it may end again at any moment.
            try {
                changes.worked(live.server());
            } catch (RuntimeException e) {
                LOG.log(Level.ERROR, "The changes to " + before.name() + " are made again with its next start", e);
            }
            // Not on this thread, because it has to go on reading before anybody can ask the server something.
            listeners.forEach(listener -> threads.execute(() -> tell(listener, on -> on.online(live.server()))));
        }
    }

    /** Servers with mods sometimes say that they cannot start, and then stay there without doing anything. */
    private void endIfItHangs(LiveServer live, int run) throws InterruptedException {
        if (!live.awaitEnd(run, second.multipliedBy(SECONDS_TO_END))) {
            runtime.stop(live.server().id(), LAST_CHANCE);
        }
    }

    private void rememberWhoPlayed(LiveServer live, Server before, Set<String> playing, Optional<Instant> at) {
        Server server = live.server();
        Set<String> now = live.players();
        if (!server.lastPlayed().equals(before.lastPlayed())) {
            Instant when = server.lastPlayed().orElseThrow();
            now.stream().filter(name -> !playing.contains(name))
                    .forEach(name -> listeners.forEach(listener -> tell(listener, on -> on.joined(server, name, when))));
            playing.stream().filter(name -> !now.contains(name))
                    .forEach(name -> listeners.forEach(listener -> tell(listener, on -> on.left(server, name, when))));
            try {
                servers.setPlayed(server.id(), server.lastPlayed().orElseThrow(), server.played());
            } catch (RuntimeException e) {
                LOG.log(Level.WARNING, "Could not write down when somebody played on " + server.name(), e);
            }
        }
        Set<String> cameOrWent = new HashSet<>(playing);
        cameOrWent.addAll(now);
        cameOrWent.removeIf(name -> playing.contains(name) && now.contains(name));
        if (!cameOrWent.isEmpty()) {
            listeners.forEach(listener -> tell(listener, on -> on.seen(server, cameOrWent, at.orElseGet(clock::instant))));
        }
    }

    private void tellOfFailure(LiveServer live, ErrorCode problem) {
        listeners.forEach(listener -> tell(listener, on -> on.failed(live.server(), problem, clock.instant())));
    }

    private static void tell(ServerEvents listener, Consumer<ServerEvents> news) {
        try {
            news.accept(listener);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Not everything that should follow from the news of a server did", e);
        }
    }

    private void launch(LiveServer live) throws InterruptedException {
        withFiles(live, () -> launchNow(live));
    }

    /** Waits for a backup that is still reading the files. */
    private static void withFiles(LiveServer live, Work work) throws InterruptedException {
        live.files().lockInterruptibly();
        try {
            work.run();
        } finally {
            live.files().unlock();
        }
    }

    private static StartChanges.Progress progressOf(LiveServer live) {
        return step -> live.become(ServerStatus.preparing(step));
    }

    private void launchNow(LiveServer live) throws InterruptedException {
        adopt(live, changes.make(live.server(), progressOf(live)));
        Server server = live.server();
        setup.prepare(server, progressOf(live).with(Step.What.MINECRAFT));
        Optional<Installation> installation = setup.installation(server);
        if (installation.isPresent()) {
            install(live, server, installation.get());
        }
        live.started(setup.maxPlayers(server));
        int otherPorts = setup.hasRunBefore(server) ? 0 : OTHER_PORTS_TO_TRY;
        while (true) {
            try {
                runtime.start(
                        new Launch(server.id(), server.java(), server.memory(), server.port(), setup.arguments(server)),
                        progressOf(live).with(Step.What.JAVA));
                live.become(ServerStatus.of(ServerState.STARTING));
                return;
            } catch (ChunkyardException e) {
                if (e.code() != ErrorCode.PORT_TAKEN || otherPorts-- == 0) {
                    throw e;
                }
                server = moveToNextPort(live);
            }
        }
    }

    private void install(LiveServer live, Server server, Installation installation) throws InterruptedException {
        IntConsumer progress = progressOf(live).with(Step.What.INSTALL);
        AtomicInteger step = new AtomicInteger();
        Deque<String> lastWords = new ArrayDeque<>();
        RunEnd end = runtime.install(
                new Launch(server.id(), server.java(), server.memory(), server.port(), installation.arguments()),
                progressOf(live).with(Step.What.JAVA), line -> {
                    // Before the first step, it downloads what it needs.
                    int now = line.contains(installation.sign()) ? step.incrementAndGet() : step.get();
                    progress.accept(Math.min(99, now * 100 / installation.steps()));
                    lastWords.addLast(line);
                    if (lastWords.size() > LAST_WORDS) {
                        lastWords.removeFirst();
                    }
                });
        if (end != RunEnd.FINISHED) {
            lastWords.forEach(line -> live.remember(LogReader.read(clock.instant(), line)));
            throw new ChunkyardException(end == RunEnd.OUT_OF_MEMORY
                    ? ErrorCode.SERVER_OUT_OF_MEMORY : ErrorCode.SOFTWARE_NOT_INSTALLED);
        }
        setup.installed(server);
    }

    private synchronized Server moveToNextPort(LiveServer live) {
        int port = freePort(live.server().port() + 1);
        servers.setPort(live.server().id(), port);
        return live.update(server -> server.onPort(port));
    }

    /** Only knows the ports of Chunkyard's own servers. Whether another program has one shows when a server starts. */
    private int freePort(int from) {
        Set<Integer> taken = Set.copyOf(fleet.values().stream().map(live -> live.server().port()).toList());
        for (int port = from; port <= LAST_PORT; port++) {
            if (!taken.contains(port)) {
                return port;
            }
        }
        throw new ChunkyardException(ErrorCode.PORT_TAKEN);
    }

    private void warnAndStop(LiveServer live, String warning, String... about) throws InterruptedException {
        for (int left = WARNING_SECONDS; left > 0 && !live.players().isEmpty() && isStopping(live); left--) {
            if (left == WARNING_SECONDS || left <= 3) {
                Object[] words = Stream.concat(Stream.of(left), Stream.of(about)).toArray();
                typeForMinecraft(live, "say " + MessageFormat.format(CHAT.getString(warning), words));
            }
            Thread.sleep(second);
        }
        end(live);
    }

    /** The same way a person would do it, because then the server saves everything and says so in its log. */
    private void end(LiveServer live) throws InterruptedException {
        // A backup that is still reading the files goes first.
        live.files().lockInterruptibly();
        try {
            if (isStopping(live)) {
                typeForMinecraft(live, "stop");
            }
        } finally {
            live.files().unlock();
        }
        for (int waited = 0; waited < SECONDS_TO_SAVE && isStopping(live); waited++) {
            Thread.sleep(second);
        }
        if (isStopping(live)) {
            runtime.stop(live.server().id(), LAST_CHANCE);
        }
    }

    /** Better than asking whether it runs, because after a restart that would be true again. */
    private static boolean isStopping(LiveServer live) {
        return live.now().status().state() == ServerState.STOPPING;
    }

    private void want(LiveServer live, boolean wanted) {
        servers.setWanted(live.server().id(), wanted);
        live.update(server -> server.wanted(wanted));
    }

    private void inBackground(LiveServer live, Work work) {
        threads.execute(() -> {
            try {
                work.run();
            } catch (InterruptedException e) {
                // Chunkyard is going down. The server is not, and nothing about it has changed.
                Thread.currentThread().interrupt();
            } catch (ChunkyardException e) {
                LOG.log(Level.WARNING, "The server " + live.server().name() + " has a problem", e);
                live.failed(e.code());
                tellOfFailure(live, e.code());
            } catch (RuntimeException e) {
                LOG.log(Level.ERROR, "The server " + live.server().name() + " has a problem", e);
                live.failed(ErrorCode.UNEXPECTED);
                tellOfFailure(live, ErrorCode.UNEXPECTED);
            }
        });
    }

    /** Something that needs the files of a server. */
    @FunctionalInterface
    public interface FileWork<T> {
        T run() throws InterruptedException;
    }

    @FunctionalInterface
    private interface Work {
        void run() throws InterruptedException;
    }
}
