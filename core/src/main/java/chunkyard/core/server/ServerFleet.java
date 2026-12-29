package chunkyard.core.server;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.text.MessageFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.Executor;
import java.util.function.IntFunction;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.account.AccountId;
import chunkyard.core.server.ServerStatus.Download;
import chunkyard.core.server.port.MinecraftReleases;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime;
import chunkyard.core.server.port.ServerRuntime.Launch;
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

    private static final int LAST_PORT = 65535;
    private static final int OTHER_PORTS_TO_TRY = 20;
    private static final int WARNING_SECONDS = 10;
    /** Saving a large world can take a while. */
    private static final int SECONDS_TO_SAVE = 180;
    private static final Duration LAST_CHANCE = Duration.ofSeconds(30);

    private final Servers servers;
    private final ServerRuntime runtime;
    private final ServerSetup setup;
    private final Executor threads;
    private final InstantSource clock;
    private final Duration second;

    /** Oldest first. */
    private final Map<ServerId, LiveServer> fleet = new LinkedHashMap<>();
    private final Set<ServerWatcher> watchers = new CopyOnWriteArraySet<>();

    /** @param threads has to run every task on a thread of its own, as most of them take as long as a server runs */
    public ServerFleet(Servers servers, ServerRuntime runtime, ServerFolders folders, MinecraftReleases releases,
            Executor threads, InstantSource clock) {
        this(servers, runtime, folders, releases, threads, clock, Duration.ofSeconds(1));
    }

    ServerFleet(Servers servers, ServerRuntime runtime, ServerFolders folders, MinecraftReleases releases,
            Executor threads, InstantSource clock, Duration second) {
        this.servers = servers;
        this.runtime = runtime;
        this.setup = new ServerSetup(releases, folders);
        this.threads = threads;
        this.clock = clock;
        this.second = second;
    }

    /** Has to be called once when Chunkyard starts. Servers that should be running and are not are started again. */
    public void resume() {
        for (Server server : servers.all()) {
            LiveServer live = new LiveServer(server, server.wanted() ? ServerState.STARTING : ServerState.OFF, watchers);
            synchronized (this) {
                fleet.put(server.id(), live);
            }
            inBackground(live, () -> resume(live));
        }
    }

    private void resume(LiveServer live) throws InterruptedException {
        ServerId id = live.server().id();
        if (live.server().wanted()) {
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

    synchronized List<ServerNow> all() {
        return fleet.values().stream().map(LiveServer::now).toList();
    }

    synchronized Optional<ServerNow> find(ServerId id) {
        return Optional.ofNullable(fleet.get(id)).map(LiveServer::now);
    }

    /** @param withPort makes the server once a free port is known */
    synchronized ServerNow add(IntFunction<Server> withPort, AccountId createdBy, Instant licenceAcceptedAt) {
        Server server = withPort.apply(freePort(Launch.MINECRAFT_PORT));
        servers.add(server, createdBy, licenceAcceptedAt);
        LiveServer live = new LiveServer(server, ServerState.OFF, watchers);
        fleet.put(server.id(), live);
        return start(server.id());
    }

    ServerNow start(ServerId id) {
        LiveServer live = get(id);
        if (live.changeFrom(NOT_RUNNING, ServerState.PREPARING)) {
            inBackground(live, () -> {
                want(live, true);
                bringUp(live);
            });
        } else if (live.now().status().state() == ServerState.STOPPING) {
            throw new ChunkyardException(ErrorCode.SERVER_BUSY);
        }
        return live.now();
    }

    ServerNow stop(ServerId id) {
        LiveServer live = get(id);
        if (live.changeFrom(RUNNING, ServerState.STOPPING)) {
            inBackground(live, () -> {
                want(live, false);
                warnAndStop(live, "stops");
            });
        } else if (live.now().status().state() == ServerState.PREPARING || live.isRestarting()) {
            throw new ChunkyardException(ErrorCode.SERVER_BUSY);
        }
        return live.now();
    }

    ServerNow restart(ServerId id) {
        LiveServer live = get(id);
        if (!live.stopToRestart()) {
            throw new ChunkyardException(
                    NOT_RUNNING.contains(live.now().status().state()) ? ErrorCode.SERVER_NOT_ONLINE : ErrorCode.SERVER_BUSY);
        }
        inBackground(live, () -> warnAndStop(live, "restarts"));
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
            runtime.type(id, "list");
        } else {
            launch(live);
        }
        read(live);
    }

    /** Reads what the server prints until it has ended, and starts it again if it was only stopped for a restart. */
    private void read(LiveServer live) throws InterruptedException {
        while (true) {
            ServerState state = live.ended(runtime.follow(live.server().id(), live::print));
            if (state == ServerState.OFF && live.server().wanted()) {
                want(live, false);
            }
            if (state != ServerState.PREPARING) {
                return;
            }
            launch(live);
        }
    }

    private void launch(LiveServer live) {
        Server server = live.server();
        setup.prepare(server, percent -> live.become(ServerStatus.downloading(Download.What.MINECRAFT, percent)));
        live.started(setup.maxPlayers(server));
        int otherPorts = setup.hasRunBefore(server) ? 0 : OTHER_PORTS_TO_TRY;
        while (true) {
            try {
                runtime.start(
                        new Launch(server.id(), server.java(), server.memory(), server.port(), JavaChoice.arguments(server)),
                        percent -> live.become(ServerStatus.downloading(Download.What.JAVA, percent)));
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

    private void warnAndStop(LiveServer live, String warning) throws InterruptedException {
        ServerId id = live.server().id();
        for (int left = WARNING_SECONDS; left > 0 && live.isSomeonePlaying() && isStopping(live); left--) {
            if (left == WARNING_SECONDS || left <= 3) {
                runtime.type(id, "say " + MessageFormat.format(CHAT.getString(warning), left));
            }
            Thread.sleep(second);
        }
        end(live);
    }

    /** The same way a person would do it, because then the server saves everything and says so in its log. */
    private void end(LiveServer live) throws InterruptedException {
        if (isStopping(live)) {
            runtime.type(live.server().id(), "stop");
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
            } catch (RuntimeException e) {
                LOG.log(Level.ERROR, "The server " + live.server().name() + " has a problem", e);
                live.failed(ErrorCode.UNEXPECTED);
            }
        });
    }

    @FunctionalInterface
    private interface Work {
        void run() throws InterruptedException;
    }
}
