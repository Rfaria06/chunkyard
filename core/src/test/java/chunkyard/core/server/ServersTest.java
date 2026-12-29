package chunkyard.core.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.account.AccountId;
import chunkyard.core.account.Actor;
import chunkyard.core.server.LogLine.Kind;
import chunkyard.core.server.port.MinecraftReleases;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime.RunEnd;
import chunkyard.core.server.port.Servers;

class ServersTest {

    private static final String DONE = "[12:00:00] [Server thread/INFO]: Done (3.210s)! For help, type \"help\"";
    private static final InstantSource CLOCK = InstantSource.fixed(Instant.parse("2026-12-29T12:00:00Z"));

    private final Actor alex = new Actor(new AccountId(UUID.randomUUID()), "alex", true);
    private final Actor robin = new Actor(new AccountId(UUID.randomUUID()), "robin", false);

    private final FakeRuntime runtime = new FakeRuntime();
    private final InMemoryServers servers = new InMemoryServers();
    private final InMemoryFolders folders = new InMemoryFolders();
    private final FakeReleases releases = new FakeReleases();
    private ExecutorService threads;
    private CreateServer create;
    private ControlServer control;
    private ViewServers view;
    private OpenJoinPage joinPage;

    ServersTest() {
        startChunkyard();
    }

    private void startChunkyard() {
        threads = Executors.newVirtualThreadPerTaskExecutor();
        var fleet = new ServerFleet(servers, runtime, folders, releases, threads, CLOCK, Duration.ofMillis(5));
        create = new CreateServer(fleet, runtime, releases, CLOCK);
        control = new ControlServer(fleet);
        view = new ViewServers(fleet);
        joinPage = new OpenJoinPage(fleet);
        fleet.resume();
    }

    @AfterEach
    void stopChunkyard() {
        threads.shutdownNow();
    }

    @Test
    void aNameIsEnoughForANewServer() {
        Server server = createServer("Winter break");

        assertThat(server.version()).isEqualTo("26.4.1");
        assertThat(server.java()).isEqualTo(25);
        assertThat(server.memory()).isEqualTo(4096);
        assertThat(server.port()).isEqualTo(25565);
        assertThat(server.owner()).isEqualTo("alex");
        waitFor(server, ServerState.STARTING);
        assertThat(run(server).launch.arguments()).containsExactly("-Xmx3072M", "-jar", "server.jar", "nogui");
        assertThat(folders.read(server.id(), "server.jar")).contains("the program of 26.4.1");
        assertThat(folders.read(server.id(), "eula.txt")).contains("eula=true\n");
        assertThat(folders.read(server.id(), "server.properties").orElseThrow())
                .contains("motd=Winter break", "white-list=true", "enforce-whitelist=true");

        run(server).prints(DONE);
        waitFor(server, ServerState.ONLINE);
        assertThat(servers.all().getFirst().wanted()).isTrue();
        assertThat(servers.licences).containsExactly(alex.id() + " at " + CLOCK.instant());
    }

    @Test
    void everyServerGetsItsOwnPortAndPicture() {
        Server first = createServer("One");
        Server second = createServer("Two");

        assertThat(second.port()).isEqualTo(first.port() + 1);
        assertThat(second.world()).isNotEqualTo(first.world());
    }

    @Test
    void theLicenceIsNeverAcceptedSilently() {
        assertRefused(ErrorCode.LICENCE_NOT_ACCEPTED,
                () -> create.create(alex, new NewServer("One", Optional.empty(), OptionalInt.empty(), false)));
        assertThat(servers.all()).isEmpty();
    }

    @Test
    void wishesThatCannotWorkAreRefused() {
        assertRefused(ErrorCode.SERVER_NAME_INVALID, () -> createServer("  "));
        assertRefused(ErrorCode.SERVER_NAME_INVALID, () -> createServer("two\nlines"));
        assertRefused(ErrorCode.VERSION_UNKNOWN,
                () -> create.create(alex, new NewServer("One", Optional.of("1.8.9"), OptionalInt.empty(), true)));
        assertRefused(ErrorCode.MEMORY_INVALID,
                () -> create.create(alex, new NewServer("One", Optional.empty(), OptionalInt.of(64_000), true)));
    }

    @Test
    void onlyAnAdminGetsToAServer() {
        ServerId id = createServer("One").id();

        assertRefused(ErrorCode.ADMIN_ONLY, () -> create.options(robin));
        assertRefused(ErrorCode.ADMIN_ONLY,
                () -> create.create(robin, new NewServer("Two", Optional.empty(), OptionalInt.empty(), true)));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> view.one(robin, id));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> control.start(robin, id));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> control.stop(robin, id));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> control.restart(robin, id));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> control.type(robin, id, "op robin"));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> view.watch(robin, Optional.of(id), new Recorder()));
        assertThat(view.all(robin)).isEmpty();

        var recorder = new Recorder();
        view.watch(robin, Optional.empty(), recorder);
        assertThat(recorder.states).isEmpty();
    }

    @Test
    void playersAreCountedFromTheLog() {
        Server server = onlineServer();

        run(server).prints(info("mika joined the game"), info("sofie (formerly known as sofia) joined the game"),
                info("<mika> robin joined the game"), info("mika left the game"));

        await(() -> players(server).equals(List.of("sofie")));
        assertThat(view.one(alex, server.id()).status().maxPlayers()).isEqualTo(20);
    }

    @Test
    void whoeverIsPlayingIsWarnedBeforeAStop() {
        Server server = onlineServer();
        run(server).prints(info("mika joined the game"));
        await(() -> players(server).contains("mika"));

        control.stop(alex, server.id());

        waitFor(server, ServerState.OFF);
        assertThat(run(server).typed).containsExactly("say The server stops in 10 seconds.",
                "say The server stops in 3 seconds.", "say The server stops in 2 seconds.",
                "say The server stops in 1 seconds.", "stop");
        assertThat(servers.all().getFirst().wanted()).isFalse();
    }

    @Test
    void anEmptyServerStopsAtOnce() {
        Server server = onlineServer();

        control.stop(alex, server.id());

        waitFor(server, ServerState.OFF);
        assertThat(run(server).typed).containsExactly("stop");
    }

    @Test
    void aServerThatHangsIsStoppedAnyway() {
        Server server = onlineServer();
        runtime.serversHang = true;

        control.stop(alex, server.id());

        waitFor(server, ServerState.OFF);
        assertThat(run(server).end()).isEqualTo(RunEnd.FINISHED);
    }

    @Test
    void aRestartRunsTheServerAgain() {
        Server server = onlineServer();
        var firstRun = run(server);

        control.restart(alex, server.id());

        await(() -> run(server) != firstRun);
        run(server).prints(DONE);
        waitFor(server, ServerState.ONLINE);
        assertThat(releases.downloads).isEqualTo(1);
    }

    @Test
    void stoppingFromInsideTheGameIsNoCrash() {
        Server server = onlineServer();

        run(server).prints(info("Stopping the server"));
        run(server).end(RunEnd.FINISHED);

        waitFor(server, ServerState.OFF);
        await(() -> !servers.all().getFirst().wanted());
    }

    @Test
    void aCrashIsExplainedAndTheServerCanBeStartedAgain() {
        Server server = onlineServer();
        run(server).prints("[12:01:00] [Server thread/ERROR]: Encountered an unexpected exception");
        run(server).end(RunEnd.FINISHED);
        waitForProblem(server, ErrorCode.SERVER_CRASHED);

        control.start(alex, server.id());
        waitFor(server, ServerState.STARTING);
        run(server).end(RunEnd.OUT_OF_MEMORY);
        waitForProblem(server, ErrorCode.SERVER_OUT_OF_MEMORY);

        control.start(alex, server.id());
        waitFor(server, ServerState.STARTING);
        run(server).end(RunEnd.FINISHED);
        waitForProblem(server, ErrorCode.SERVER_CRASHED);
    }

    @Test
    void aFailedDownloadCanBeTriedAgain() {
        releases.offline = true;
        Server server = createServer("One");
        waitForProblem(server, ErrorCode.DOWNLOAD_FAILED);

        releases.offline = false;
        control.start(alex, server.id());

        waitFor(server, ServerState.STARTING);
    }

    @Test
    void aServerNobodyKnowsYetMovesAwayFromATakenPort() {
        runtime.portsOfOtherPrograms.addAll(List.of(25565, 25566));

        Server server = createServer("One");

        waitFor(server, ServerState.STARTING);
        assertThat(view.one(alex, server.id()).server().port()).isEqualTo(25567);
        assertThat(servers.all().getFirst().port()).isEqualTo(25567);
    }

    @Test
    void aServerFriendsKnowKeepsItsPort() {
        Server server = onlineServer();
        folders.write(server.id(), "logs", "");
        control.stop(alex, server.id());
        waitFor(server, ServerState.OFF);
        runtime.portsOfOtherPrograms.add(server.port());

        control.start(alex, server.id());

        waitForProblem(server, ErrorCode.PORT_TAKEN);
        assertThat(servers.all().getFirst().port()).isEqualTo(server.port());
    }

    @Test
    void serversGoOnWhileChunkyardIsAway() {
        Server running = onlineServer();
        run(running).prints(info("mika joined the game"));
        Server ended = createServer("Two");
        waitFor(ended, ServerState.STARTING);
        Server off = createServer("Three");
        waitFor(off, ServerState.STARTING);
        control.stop(alex, off.id());
        waitFor(off, ServerState.OFF);
        var runBefore = run(running);

        stopChunkyard();
        run(ended).end(RunEnd.FAILED);
        startChunkyard();

        await(() -> players(running).equals(List.of("mika")));
        assertThat(run(running)).isSameAs(runBefore);
        assertThat(run(running).typed).containsExactly("list");
        await(() -> run(ended).end() == null);
        waitFor(ended, ServerState.STARTING);
        waitFor(off, ServerState.OFF);
    }

    @Test
    void theAnswerToListIsEnoughToKnowAServer() {
        Server server = createServer("One");
        waitFor(server, ServerState.STARTING);

        run(server).prints(info("There are 2 of a max of 20 players online: mika, sofie"));

        await(() -> players(server).equals(List.of("mika", "sofie")));
    }

    @Test
    void chunkyardStartsWhereNoServerCanRun() {
        Server server = onlineServer();
        stopChunkyard();
        runtime.reachable = false;

        startChunkyard();

        waitForProblem(server, ErrorCode.SERVERS_CANNOT_RUN);
        assertRefused(ErrorCode.SERVERS_CANNOT_RUN, () -> create.options(alex));
    }

    @Test
    void theConsoleShowsWhatWasPrintedAndTyped() {
        Server server = onlineServer();
        var recorder = new Recorder();

        Runnable stopWatching = view.watch(alex, Optional.of(server.id()), recorder);
        control.type(alex, server.id(), " /time set day ");
        run(server).prints(info("Set the time to 1000"));

        await(() -> recorder.lines.size() == 3);
        assertThat(recorder.lines).extracting(LogLine::kind).containsExactly(Kind.NORMAL, Kind.COMMAND, Kind.NORMAL);
        assertThat(recorder.lines.getLast().text()).isEqualTo("Set the time to 1000");
        assertThat(recorder.states).containsExactly(ServerState.ONLINE);
        assertThat(run(server).typed).containsExactly("time set day");
        assertRefused(ErrorCode.COMMAND_INVALID, () -> control.type(alex, server.id(), "say hi\nstop"));

        stopWatching.run();
        control.stop(alex, server.id());
        waitFor(server, ServerState.OFF);
        assertThat(recorder.states).containsExactly(ServerState.ONLINE);
        assertRefused(ErrorCode.SERVER_NOT_ONLINE, () -> control.type(alex, server.id(), "list"));
    }

    @Test
    void theJoinPageOnlyNeedsItsLink() {
        Server server = onlineServer();
        run(server).prints(info("mika joined the game"));
        await(() -> players(server).contains("mika"));

        assertThat(joinPage.open(server.joinKey()))
                .isEqualTo(new JoinPage("One", server.world(), "26.4.1", "alex", 25565, true, 1));
        assertRefused(ErrorCode.JOIN_LINK_UNKNOWN, () -> joinPage.open(new JoinKey("guessed")));
    }

    private Server createServer(String name) {
        return create.create(alex, new NewServer(name, Optional.empty(), OptionalInt.empty(), true)).server();
    }

    private Server onlineServer() {
        Server server = createServer("One");
        waitFor(server, ServerState.STARTING);
        run(server).prints(DONE);
        waitFor(server, ServerState.ONLINE);
        return server;
    }

    private FakeRuntime.Run run(Server server) {
        return runtime.runs.get(server.id());
    }

    private List<String> players(Server server) {
        return view.one(alex, server.id()).status().players();
    }

    private void waitFor(Server server, ServerState state) {
        await(() -> view.one(alex, server.id()).status().state() == state);
    }

    private void waitForProblem(Server server, ErrorCode problem) {
        await(() -> view.one(alex, server.id()).status().problem().equals(Optional.of(problem)));
    }

    private static String info(String text) {
        return "[12:00:01] [Server thread/INFO]: " + text;
    }

    private static void await(BooleanSupplier condition) {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("Waited for too long").isLessThan(deadline);
            try {
                Thread.sleep(2);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private static void assertRefused(ErrorCode code, ThrowingCallable request) {
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(request)
                .extracting(ChunkyardException::code).isEqualTo(code);
    }

    private static final class Recorder implements ServerWatcher {

        final List<ServerState> states = new CopyOnWriteArrayList<>();
        final List<LogLine> lines = new CopyOnWriteArrayList<>();

        @Override
        public void changed(ServerNow now) {
            states.add(now.status().state());
        }

        @Override
        public void console(List<LogLine> newest) {
            lines.clear();
            lines.addAll(newest);
        }

        @Override
        public void line(LogLine line) {
            lines.add(line);
        }
    }

    private static final class InMemoryServers implements Servers {

        private final Map<ServerId, Server> byId = new LinkedHashMap<>();
        final List<String> licences = new ArrayList<>();

        @Override
        public synchronized List<Server> all() {
            return List.copyOf(byId.values());
        }

        @Override
        public synchronized void add(Server server, AccountId createdBy, Instant licenceAcceptedAt) {
            byId.put(server.id(), server);
            licences.add(createdBy + " at " + licenceAcceptedAt);
        }

        @Override
        public void setWanted(ServerId id, boolean wanted) {
            change(id, server -> server.wanted(wanted));
        }

        @Override
        public void setPort(ServerId id, int port) {
            change(id, server -> server.onPort(port));
        }

        private synchronized void change(ServerId id, UnaryOperator<Server> change) {
            byId.computeIfPresent(id, (same, server) -> change.apply(server));
        }
    }

    private static final class InMemoryFolders implements ServerFolders {

        private final Map<String, String> files = new HashMap<>();

        @Override
        public synchronized boolean contains(ServerId server, String path) {
            return files.containsKey(server + path);
        }

        @Override
        public synchronized Optional<String> read(ServerId server, String path) {
            return Optional.ofNullable(files.get(server + path));
        }

        @Override
        public synchronized void write(ServerId server, String path, String content) {
            files.put(server + path, content);
        }

        @Override
        public void save(ServerId server, String path, InputStream content, String sha1) {
            try {
                write(server, path, new String(content.readAllBytes()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private static final class FakeReleases implements MinecraftReleases {

        boolean offline;
        int downloads;

        @Override
        public List<String> versions() {
            return List.of("26.4.1", "1.17.1", "1.12.2", "1.12.1", "1.8.9");
        }

        @Override
        public ServerProgram program(String version) {
            return new ServerProgram("the program of " + version, "", 21, version.startsWith("26") ? 25 : 8);
        }

        @Override
        public InputStream download(ServerProgram program) {
            if (offline) {
                throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED);
            }
            downloads++;
            return new ByteArrayInputStream(program.address().getBytes());
        }
    }
}
