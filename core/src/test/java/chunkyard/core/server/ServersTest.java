package chunkyard.core.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.account.AccessBook;
import chunkyard.core.account.AccountId;
import chunkyard.core.account.Actor;
import chunkyard.core.account.InMemoryHelpers;
import chunkyard.core.activity.Diary;
import chunkyard.core.activity.InMemoryActivities;
import chunkyard.core.server.CheckConnection.Connection;
import chunkyard.core.server.CheckConnection.Result;
import chunkyard.core.server.LogLine.Kind;
import chunkyard.core.server.ServerStatus.Step;
import chunkyard.core.server.port.OutsideView.Sight;
import chunkyard.core.server.port.ServerRuntime.RunEnd;

class ServersTest {

    private static final String DONE = "[12:00:00] [Server thread/INFO]: Done (3.210s)! For help, type \"help\"";
    private static final InstantSource CLOCK = InstantSource.fixed(Instant.parse("2026-12-29T12:00:00Z"));

    private final Actor alex = new Actor(new AccountId(UUID.randomUUID()), "alex", true);
    private final InMemoryActivities activities = new InMemoryActivities();
    private final Diary diary = new Diary(activities, CLOCK);
    private final AccessBook access = new AccessBook(new InMemoryHelpers());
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
    private CheckConnection connection;
    /** Who has been looked at from outside, and what can be seen from there. */
    private final List<String> lookedAt = new CopyOnWriteArrayList<>();
    private boolean visible;

    ServersTest() {
        startChunkyard();
    }

    private void startChunkyard() {
        threads = Executors.newVirtualThreadPerTaskExecutor();
        var programs = new ServerPrograms(releases,
                List.of(new FakeSoftware(ServerKind.PAPER), new FakeSoftware(ServerKind.FABRIC),
                        new FakeSoftware(ServerKind.NEOFORGE), new FakeSoftware(ServerKind.FORGE)), folders, CLOCK);
        var fleet = QuickFleet.of(servers, runtime, folders, programs, StartChanges.NONE, threads, CLOCK);
        create = new CreateServer(fleet, runtime, programs, diary, CLOCK);
        control = new ControlServer(fleet, diary);
        view = new ViewServers(fleet, access);
        joinPage = new OpenJoinPage(fleet, new ServerProperties(folders), new FriendVersions(releases));
        connection = new CheckConnection(fleet, (host, port) -> {
            lookedAt.add(host + ":" + port);
            return new Sight(visible, Optional.of("203.0.113.7"));
        });
        fleet.resume(Set.of());
    }

    @AfterEach
    void stopChunkyard() {
        threads.shutdownNow();
    }

    @Test
    void aServerForPluginsGetsWhatLoadsThem() {
        Server server = create.create(alex, new NewServer("Two", ServerKind.PAPER, Optional.empty(), OptionalInt.empty(),
                true, true)).server();
        waitFor(server, ServerState.STARTING);

        assertThat(run(server).launch.arguments())
                .containsExactly("-Xmx3072M", "-Dbuild=1", "-jar", "server.jar", "nogui");
        assertThat(folders.read(server.id(), "original.jar")).contains("the program of 26.4.1");
        assertThat(folders.read(server.id(), "server.jar")).contains("server.jar of PAPER 1");
        run(server).prints("[12:00:00 INFO]: Done (3.210s)! For help, type \"help\"");
        waitFor(server, ServerState.ONLINE);
        control.stop(alex, server.id());
        waitFor(server, ServerState.OFF);
        assertThat(run(server).typed).containsExactly("minecraft:stop");

        FakeSoftware.build = "2";
        folders.delete(server.id(), "libraries/library-1.jar");
        control.start(alex, server.id());
        waitFor(server, ServerState.STARTING);
        assertThat(folders.read(server.id(), "server.jar")).contains("server.jar of PAPER 2");
        assertThat(folders.contains(server.id(), "libraries/library-2.jar")).isTrue();
    }

    @Test
    void anInstallerRunsOnceBeforeTheServer() {
        List<Integer> percents = new CopyOnWriteArrayList<>();
        view.watch(alex, Optional.empty(), new ServerWatcher() {
            @Override
            public void changed(ServerNow now) {
                now.status().step().filter(step -> step.what() == Step.What.INSTALL)
                        .ifPresent(step -> percents.add(step.percent()));
            }

            @Override
            public void gone(ServerId server) {
                // Only the steps matter here.
            }

            @Override
            public void console(List<LogLine> lines) {
                // Only the steps matter here.
            }

            @Override
            public void line(LogLine line) {
                // Only the steps matter here.
            }
        });
        runtime.installer = (launch, output) -> {
            output.accept("[12:00:00] [main/ERROR]: The connection broke");
            return RunEnd.FAILED;
        };
        Server server = create.create(alex, new NewServer("Two", ServerKind.NEOFORGE, Optional.empty(), OptionalInt.empty(),
                true, true)).server();
        waitFor(server, ServerState.FAILED);
        assertThat(view.one(alex, server.id()).status().problem()).contains(ErrorCode.SOFTWARE_NOT_INSTALLED);
        assertThat(folders.contains(server.id(), "installer.jar")).isTrue();

        runtime.installer = (launch, output) -> {
            assertThat(launch.arguments()).containsExactly("-jar", "installer.jar");
            assertThat(folders.contains(server.id(), "installer.jar")).isTrue();
            List.of("Hello", "Step: one", "Step: two").forEach(output);
            folders.write(server.id(), "libraries/arguments-1.txt", "made here");
            folders.write(server.id(), "run.sh", "nobody needs this");
            return RunEnd.FINISHED;
        };
        control.start(alex, server.id());
        waitFor(server, ServerState.STARTING);

        assertThat(run(server).launch.arguments())
                .containsExactly("-Xmx3072M", "@libraries/arguments-1.txt", "nogui");
        assertThat(percents).containsExactly(0, 0, 25, 50);
        assertThat(folders.contains(server.id(), "installer.jar")).isFalse();
        assertThat(folders.contains(server.id(), "run.sh")).isFalse();
        runtime.installer = (launch, output) -> {
            throw new AssertionError("Once is enough");
        };
        run(server).prints(DONE);
        waitFor(server, ServerState.ONLINE);
        control.restart(alex, server.id());
        waitFor(server, ServerState.STARTING);

        // Without a part of what the installer made, everything is done anew.
        run(server).prints(DONE);
        waitFor(server, ServerState.ONLINE);
        control.stop(alex, server.id());
        waitFor(server, ServerState.OFF);
        FakeSoftware.build = "2";
        folders.delete(server.id(), "libraries/arguments-1.txt");
        runtime.installer = (launch, output) -> RunEnd.FINISHED;
        control.start(alex, server.id());
        waitFor(server, ServerState.STARTING);
        assertThat(run(server).launch.arguments()).contains("@libraries/arguments-2.txt");
        assertThat(folders.contains(server.id(), "libraries/library-1.jar")).isFalse();
    }

    @Test
    void aServerThatSaysItCannotStartAndStaysThereIsEnded() {
        Server server = create.create(alex, new NewServer("Two", ServerKind.FORGE, Optional.empty(), OptionalInt.empty(),
                true, true)).server();
        waitFor(server, ServerState.STARTING);

        run(server).prints("[12:00:00] [main/ERROR] [minecraft/Main]: Failed to start the minecraft server",
                "Loading errors encountered: [", "\tMaps (maps) has failed to load correctly");
        waitFor(server, ServerState.FAILED);

        assertThat(run(server).end()).isEqualTo(RunEnd.FINISHED);
        assertThat(view.one(alex, server.id()).status().problem()).contains(ErrorCode.MODS_KEEP_IT_DOWN);

        control.start(alex, server.id());
        waitFor(server, ServerState.STARTING);
        run(server).prints("\tForge: 47.4.10[12:00:00] [main/ERROR] [minecraft/Main]: Failed to start the minecraft server");
        waitForProblem(server, ErrorCode.SERVER_CRASHED);
    }

    @Test
    void whoeverChoosesAnUnfinishedVersionGetsTheNextOnesAsWell() {
        releases.unfinished = List.of("26.5-snapshot-1", "24w10a");
        FakeSoftware.versions = Set.of("1.17.1");
        FakeSoftware.unfinished = Set.of("26.4.1", "26.5-snapshot-1");
        assertThat(create.options(alex).unfinished())
                .containsEntry(ServerKind.VANILLA, List.of("26.5-snapshot-1"))
                .containsEntry(ServerKind.PAPER, List.of("26.5-snapshot-1", "26.4.1"));

        Server daring = create.create(alex, new NewServer("One", ServerKind.VANILLA, Optional.of("26.5-snapshot-1"),
                OptionalInt.empty(), true, true)).server();

        assertThat(daring.daring()).isTrue();
        assertThat(createServer("Two").daring()).isFalse();
    }

    @Test
    void onlyFinishedVersionsWithSoftwareAreOffered() {
        assertThat(create.options(alex).versions())
                .containsEntry(ServerKind.VANILLA, List.of("26.4.1", "1.17.1", "1.12.2"))
                .containsEntry(ServerKind.FABRIC, List.of("26.4.1", "1.17.1"));
        assertRefused(ErrorCode.VERSION_UNKNOWN, () -> create.create(alex,
                new NewServer("One", ServerKind.FABRIC, Optional.of("1.12.2"), OptionalInt.empty(), true, true)));

        FakeSoftware.offline = true;

        assertThat(create.options(alex).versions()).containsEntry(ServerKind.PAPER, List.of())
                .containsEntry(ServerKind.VANILLA, List.of("26.4.1", "1.17.1", "1.12.2"));
        FakeSoftware.offline = false;
    }

    @Test
    void aServerCanWaitUntilItsModsAreChosen() {
        Server server = create.create(alex, new NewServer("Two", ServerKind.FABRIC, Optional.empty(), OptionalInt.empty(),
                false, true)).server();

        assertThat(view.one(alex, server.id()).status().state()).isEqualTo(ServerState.OFF);
        assertThat(folders.files(server.id())).isEmpty();
    }

    @Test
    void somebodyOutsideLooksWhetherFriendsCanReachAServer() {
        Server server = createServer("One");
        assertRefused(ErrorCode.SERVER_NOT_ONLINE, () -> connection.check(alex, server.id(), "play.example.com"));
        waitFor(server, ServerState.STARTING);
        run(server).prints(DONE);
        waitFor(server, ServerState.ONLINE);

        assertThat(connection.check(alex, server.id(), "play.example.com"))
                .isEqualTo(new Connection(Result.NOT_REACHED, Optional.of("203.0.113.7")));
        visible = true;
        assertThat(connection.check(alex, server.id(), "play.example.com").result()).isEqualTo(Result.REACHED);
        assertRefused(ErrorCode.ADMIN_ONLY, () -> connection.check(robin, server.id(), "play.example.com"));
        assertThat(lookedAt).containsExactly("play.example.com:25565", "play.example.com:25565");
    }

    @ParameterizedTest
    @ValueSource(strings = {"localhost", "127.0.0.1", "192.168.178.20", "10.0.0.5", "172.20.1.1", "100.100.3.4", "169.254.1.1",
            "nas", "nas.local", "nas.fritz.box", "server.home.arpa", "::1", "[fd12:3456::1]", "fe80::1"})
    void nobodyOutsideIsAskedAboutAnAddressThatOnlyCountsAtHome(String host) {
        Server server = createServer("One");
        waitFor(server, ServerState.STARTING);
        run(server).prints(DONE);
        waitFor(server, ServerState.ONLINE);

        assertThat(connection.check(alex, server.id(), host)).isEqualTo(new Connection(Result.ONLY_AT_HOME, Optional.empty()));
        assertThat(lookedAt).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"172.32.0.1", "100.128.0.1", "10.example.com", "192.0.2.1", "2001:db8::1", "local.example.com"})
    void everythingElseCanBeSeenFromOutside(String host) {
        Server server = createServer("One");
        waitFor(server, ServerState.STARTING);
        run(server).prints(DONE);
        waitFor(server, ServerState.ONLINE);

        assertThat(connection.check(alex, server.id(), host).result()).isEqualTo(Result.NOT_REACHED);
    }

    @Test
    void aNewServerLeavesTheOthersTheirMemory() {
        runtime.memory = 8_000;
        assertThat(create.options(alex).memory().usual()).isEqualTo(2048);
        runtime.memory = 16_000;
        assertThat(create.options(alex).memory().usual()).isEqualTo(4096);

        create.create(alex, new NewServer("Big", ServerKind.VANILLA, Optional.empty(), OptionalInt.of(12_288), true,
                true));

        assertThat(create.options(alex).memory()).isEqualTo(new MemoryRange(2048, 2048, 14_336));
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
        assertThat(second.picture()).isNotEqualTo(first.picture());
    }

    @Test
    void theLicenceIsNeverAcceptedSilently() {
        assertRefused(ErrorCode.LICENCE_NOT_ACCEPTED,
                () -> create.create(alex, new NewServer("One", ServerKind.VANILLA, Optional.empty(), OptionalInt.empty(), true,
                        false)));
        assertThat(servers.all()).isEmpty();
    }

    @Test
    void wishesThatCannotWorkAreRefused() {
        assertRefused(ErrorCode.SERVER_NAME_INVALID, () -> createServer("  "));
        assertRefused(ErrorCode.SERVER_NAME_INVALID, () -> createServer("two\nlines"));
        assertRefused(ErrorCode.VERSION_UNKNOWN,
                () -> create.create(alex, new NewServer("One", ServerKind.VANILLA, Optional.of("1.8.9"), OptionalInt.empty(), true,
                        true)));
        assertRefused(ErrorCode.MEMORY_INVALID,
                () -> create.create(alex, new NewServer("One", ServerKind.VANILLA, Optional.empty(), OptionalInt.of(64_000), true,
                        true)));
    }

    @Test
    void onlyAnAdminGetsToAServer() {
        ServerId id = createServer("One").id();

        assertRefused(ErrorCode.ADMIN_ONLY, () -> create.options(robin));
        assertRefused(ErrorCode.ADMIN_ONLY,
                () -> create.create(robin, new NewServer("Two", ServerKind.VANILLA, Optional.empty(), OptionalInt.empty(), true,
                        true)));
        assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> view.one(robin, id));
        assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> control.start(robin, id));
        assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> control.stop(robin, id));
        assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> control.restart(robin, id));
        assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> control.type(robin, id, "op robin"));
        assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> view.watch(robin, Optional.of(id), new Recorder()));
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
    void aServerIsStartedAgainAfterACrashUntilThatMakesNoSense() {
        Server server = onlineServer();
        for (int crash = 1; crash < 3; crash++) {
            var crashed = run(server);
            crashed.prints("[12:01:00] [Server thread/ERROR]: Encountered an unexpected exception");
            crashed.end(RunEnd.FINISHED);
            await(() -> run(server) != crashed);
            waitFor(server, ServerState.STARTING);
            var recorder = new Recorder();
            view.watch(alex, Optional.of(server.id()), recorder).run();
            assertThat(recorder.lines).extracting(LogLine::text).contains("Encountered an unexpected exception");
            run(server).prints(DONE);
            waitFor(server, ServerState.ONLINE);
        }
        assertThat(servers.all().getFirst().wanted()).isTrue();
        run(server).end(RunEnd.OUT_OF_MEMORY);
        waitForProblem(server, ErrorCode.SERVER_OUT_OF_MEMORY);

        control.start(alex, server.id());
        waitFor(server, ServerState.STARTING);
        run(server).prints(DONE);
        waitFor(server, ServerState.ONLINE);
        var crashed = run(server);
        crashed.end(RunEnd.FAILED);
        await(() -> run(server) != crashed);
    }

    @Test
    void aServerThatCannotEvenStartIsExplained() {
        Server server = createServer("One");
        waitFor(server, ServerState.STARTING);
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
        assertThat(run(running).typed).containsExactly("save-on", "list");
        await(() -> run(ended).end() == null);
        waitFor(ended, ServerState.STARTING);
        waitFor(off, ServerState.OFF);
    }

    @Test
    void aServerPausesWhileNobodyIsThere() {
        Server server = onlineServer();
        assertThat(isPaused(server)).isFalse();

        run(server).prints(info("Server empty for 60 seconds, pausing"));
        await(() -> isPaused(server));
        assertThat(joinPage.open(server.joinKey())).matches(page -> page.online() && page.paused());
        run(server).prints(info("Automatic saving is now enabled"));
        run(server).prints(info("mika joined the game"));
        await(() -> !isPaused(server));
        assertThat(joinPage.open(server.joinKey())).matches(page -> page.online() && !page.paused());

        run(server).prints(info("mika left the game"), info("Server empty for 60 seconds, pausing"));
        await(() -> isPaused(server));
        stopChunkyard();
        startChunkyard();
        await(() -> isPaused(server));
        assertThat(view.one(alex, server.id()).status().state()).isEqualTo(ServerState.ONLINE);

        control.restart(alex, server.id());
        waitFor(server, ServerState.STARTING);
        run(server).prints(DONE);
        waitFor(server, ServerState.ONLINE);
        assertThat(isPaused(server)).isFalse();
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
                .isEqualTo(new JoinPage("One", server.picture(), "26.4.1", List.of("26.4.1"), "alex", 25565, true, false, 1,
                        false));
        assertRefused(ErrorCode.JOIN_LINK_UNKNOWN, () -> joinPage.open(new JoinKey("guessed")));
    }

    private Server createServer(String name) {
        return create.create(alex, new NewServer(name, ServerKind.VANILLA, Optional.empty(), OptionalInt.empty(), true,
                        true)).server();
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

    private boolean isPaused(Server server) {
        return view.one(alex, server.id()).status().paused();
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
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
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
        public void gone(ServerId server) {
            throw new AssertionError("No server goes away in these tests");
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
}
