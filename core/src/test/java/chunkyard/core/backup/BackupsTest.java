package chunkyard.core.backup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.account.AccessBook;
import chunkyard.core.account.AccountId;
import chunkyard.core.account.Actor;
import chunkyard.core.account.InMemoryHelpers;
import chunkyard.core.activity.Diary;
import chunkyard.core.activity.InMemoryActivities;
import chunkyard.core.backup.Attention.Kind;
import chunkyard.core.backup.Backup.Reason;
import chunkyard.core.backup.Backup.UsedWorld;
import chunkyard.core.installation.port.Settings;
import chunkyard.core.job.Job;
import chunkyard.core.job.JobEnd;
import chunkyard.core.job.JobEnd.Outcome;
import chunkyard.core.job.JobId;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobNow;
import chunkyard.core.job.JobRunner;
import chunkyard.core.server.ControlServer;
import chunkyard.core.server.CreateServer;
import chunkyard.core.server.FakeReleases;
import chunkyard.core.server.FakeRuntime;
import chunkyard.core.server.InMemoryFolders;
import chunkyard.core.server.InMemoryServers;
import chunkyard.core.server.NewServer;
import chunkyard.core.server.QuickFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.ViewServers;
import chunkyard.core.server.port.ServerRuntime.RunEnd;
import chunkyard.core.world.WorldShelf;

class BackupsTest {

    /** A Tuesday. */
    private static final Instant START = Instant.parse("2026-12-29T12:00:00Z");

    private final Actor alex = new Actor(new AccountId(UUID.randomUUID()), "alex", true);
    private final Actor robin = new Actor(new AccountId(UUID.randomUUID()), "robin", false);

    private final FakeRuntime runtime = new FakeRuntime();
    private final InMemoryServers servers = new InMemoryServers();
    private final InMemoryFolders folders = new InMemoryFolders();
    private final InMemoryStorage storage = new InMemoryStorage();
    private final InMemoryJobs jobs = new InMemoryJobs();
    private final InMemorySettings settings = new InMemorySettings();
    private final InMemoryActivities activities = new InMemoryActivities();
    private final AccessBook access = new AccessBook(new InMemoryHelpers());
    private ExecutorService threads;
    private CreateServer create;
    private ControlServer control;
    private ViewServers view;
    private ManageBackups backups;
    private ManageTasks tasks;
    private Timetable timetable;
    /** Otherwise it stands still, so that a test can say when something is due. */
    private volatile boolean timeMoves;

    BackupsTest() {
        runtime.now = START;
        startChunkyard();
    }

    private void startChunkyard() {
        InstantSource clock = () -> timeMoves ? runtime.now = runtime.now.plusMillis(1) : runtime.now;
        var releases = new FakeReleases();
        var plan = new BackupPlan(settings);
        var diary = new Diary(activities, clock);
        threads = Executors.newVirtualThreadPerTaskExecutor();
        var fleet = QuickFleet.of(servers, runtime, folders, releases, threads, clock);
        var vault = new BackupVault(storage, folders);
        var runner = new JobRunner(jobs, threads, clock);
        var shelf = new WorldShelf(folders, new ServerProperties(folders));
        var programs = new ServerPrograms(releases, List.of(), folders, clock);
        new BackupWork(fleet, vault, new SafetyNet(vault, shelf, programs, clock), shelf, servers, plan, diary, clock,
                ZoneOffset.UTC).teach(runner);
        timetable = new Timetable(fleet, vault, runner, jobs, plan, folders, List.of(), clock, ZoneOffset.UTC);
        create = new CreateServer(fleet, runtime, programs, diary, clock);
        control = new ControlServer(fleet, diary);
        view = new ViewServers(fleet, access);
        backups = new ManageBackups(fleet, vault, runner, plan, diary);
        tasks = new ManageTasks(timetable, runner, jobs, access);
        fleet.resume(runner.unfinished(JobKind.GO_BACK));
        runner.resume();
    }

    @AfterEach
    void stopChunkyard() throws InterruptedException {
        threads.shutdownNow();
        threads.awaitTermination(5, TimeUnit.SECONDS);
    }

    @Test
    void aServerStaysOnlineAndDoesNotSaveWhileItIsBackedUp() {
        ServerId server = onlineServer();
        folders.write(server, "world/region/r.0.0.mca", "a castle");
        folders.write(server, "logs/latest.log", "what happened");
        prints(server, "mika joined the game");
        folders.beforeOpening = path -> assertThat(typed(server)).endsWith("save-off", "save-all flush");

        Backup backup = backUp(server);

        assertThat(state(server)).isEqualTo(ServerState.ONLINE);
        assertThat(typed(server)).endsWith("save-off", "save-all flush", "save-on");
        assertThat(backup.reason()).isEqualTo(Reason.ASKED);
        assertThat(backup.madeBy()).contains("alex");
        assertThat(backup.playing()).isEqualTo(1);
        assertThat(unzip(server, backup)).containsEntry("world/region/r.0.0.mca", "a castle")
                .containsKeys("server.jar", "server.properties", "eula.txt")
                .doesNotContainKey("logs/latest.log");
    }

    @Test
    void whatDidNotChangeIsNeitherReadNorStoredAgain() {
        ServerId server = onlineServer();
        folders.write(server, "world/level.dat", "level");
        folders.write(server, "world/region/r.0.0.mca", "a castle");
        folders.write(server, "world/region/r.0.1.mca", "a castle");
        backUp(server);
        int contents = storage.list("files/").size();
        folders.opened = 0;

        folders.write(server, "world/region/r.0.1.mca", "a bigger castle");
        backUp(server);

        // Once to find out what is in it, and once to store it.
        assertThat(folders.opened).isEqualTo(2);
        assertThat(storage.list("files/")).hasSize(contents + 1);
        assertThat(lastJob().end().orElseThrow().result().newBytes()).isEqualTo("a bigger castle".length());
    }

    @Test
    void aFileThatChangesWhileItIsCopiedIsCopiedAgain() {
        ServerId server = onlineServer();
        folders.write(server, "world/playerdata/mika.dat", "holds dirt");
        var changes = new ArrayDeque<>(List.of("holds a sword", "holds diamonds"));
        folders.beforeOpening = path -> {
            if (path.equals("world/playerdata/mika.dat") && !changes.isEmpty()) {
                folders.write(server, path, changes.poll());
            }
        };

        assertThat(unzip(server, backUp(server))).containsEntry("world/playerdata/mika.dat", "holds diamonds");
    }

    @Test
    void aServerThatCrashesDuringItsBackupIsSavedAsItEnded() {
        ServerId server = onlineServer();
        var crashed = runtime.runs.get(server);
        folders.write(server, "world/level.dat", "before");
        folders.beforeOpening = path -> {
            folders.beforeOpening = other -> {
            };
            folders.write(server, "world/level.dat", "saved at the end");
            crashed.end(RunEnd.FAILED);
            await(() -> state(server) == ServerState.PREPARING);
        };

        assertThat(unzip(server, backUp(server))).containsEntry("world/level.dat", "saved at the end");
        assertThat(crashed.typed).doesNotContain("save-on");
        // It is only started again once nobody reads its files anymore.
        await(() -> state(server) == ServerState.STARTING);
    }

    @Test
    void goingBackLeavesOtherWorldsAsTheyAre() {
        ServerId server = onlineServer();
        var properties = new ServerProperties(folders);
        folders.write(server, "world/level.dat", "the first world");
        folders.write(server, "world-snow/level.dat", "untouched snow");
        Backup before = backUp(server);
        assertThat(before.world()).isEqualTo(new UsedWorld("world", Optional.empty()));

        folders.write(server, "world/level.dat", "the first world, blown up");
        folders.write(server, "world-snow/level.dat", "snow with a castle");
        folders.write(server, "world-new/level.dat", "started since");
        properties.change(server, Map.of("level-name", "world-snow"));
        assertThat(backUp(server).world()).isEqualTo(new UsedWorld("world-snow", Optional.of("world-snow")));
        backups.goBack(alex, server, before.id());
        assertThat(waitForJob().outcome()).isEqualTo(Outcome.DONE);

        assertThat(folders.read(server, "world/level.dat")).contains("the first world");
        assertThat(folders.read(server, "world-snow/level.dat")).contains("snow with a castle");
        assertThat(folders.read(server, "world-new/level.dat")).contains("started since");
        assertThat(properties.get(server, "level-name").orElse("world")).isEqualTo("world");

        await(() -> state(server) == ServerState.STARTING);
        prints(server, "Done (3.210s)! For help, type \"help\"");
        await(() -> state(server) == ServerState.ONLINE);
        folders.delete(server, "world-snow");
        backups.goBack(alex, server, before.id());
        assertThat(waitForJob().outcome()).isEqualTo(Outcome.DONE);
        assertThat(folders.read(server, "world-snow/level.dat")).contains("untouched snow");
    }

    @Test
    void aStopWaitsUntilTheBackupHasReadEverything() throws Exception {
        ServerId server = onlineServer();
        var reading = new CountDownLatch(1);
        var goOn = new CountDownLatch(1);
        folders.beforeOpening = path -> {
            reading.countDown();
            waitFor(goOn);
        };
        backups.backUp(alex, server);
        reading.await();

        control.stop(alex, server);
        Thread.sleep(50);
        assertThat(typed(server)).doesNotContain("stop");
        assertRefused(ErrorCode.JOB_RUNNING, () -> backups.backUp(alex, server));

        goOn.countDown();
        await(() -> state(server) == ServerState.OFF);
        assertThat(typed(server)).endsWith("save-on", "stop");
        assertThat(waitForJob().outcome()).isEqualTo(Outcome.DONE);
    }

    @Test
    void aServerThatIsOffIsBackedUpAsItIs() {
        ServerId server = onlineServer();
        control.stop(alex, server);
        await(() -> state(server) == ServerState.OFF);

        assertThat(unzip(server, backUp(server))).containsKey("server.jar");
        assertThat(typed(server)).endsWith("stop");
    }

    @Test
    void goingBackCanBeUndone() {
        ServerId server = onlineServer();
        folders.write(server, "world/region/r.0.0.mca", "a castle");
        folders.write(server, "world/region/r.5.5.mca", "a village");
        folders.write(server, "banned-players.json", "[]");
        Backup castle = backUp(server);
        folders.write(server, "world/region/r.0.0.mca", "a crater");
        folders.write(server, "world/region/r.9.9.mca", "new land");
        folders.delete(server, "world/region/r.5.5.mca");
        folders.write(server, "banned-players.json", "[griefer]");
        folders.write(server, "logs/latest.log", "boom");
        prints(server, "mika joined the game");
        await(() -> !view.one(alex, server).status().players().isEmpty());
        runtime.now = START.plusSeconds(3600);
        var firstRun = runtime.runs.get(server);

        backups.goBack(alex, server, castle.id());
        assertThat(waitForJob().outcome()).isEqualTo(Outcome.DONE);

        assertThat(firstRun.typed).contains("say The server goes back to an earlier backup in 10 seconds. "
                + "You can join again soon after.", "stop");
        await(() -> runtime.runs.get(server) != firstRun && state(server) == ServerState.STARTING);
        assertThat(folders.read(server, "world/region/r.0.0.mca")).contains("a castle");
        assertThat(folders.read(server, "world/region/r.5.5.mca")).contains("a village");
        assertThat(folders.contains(server, "world/region/r.9.9.mca")).isFalse();
        assertThat(folders.read(server, "banned-players.json")).contains("[griefer]");
        assertThat(folders.read(server, "logs/latest.log")).contains("boom");

        Backup before = backups.list(alex, server).getFirst();
        assertThat(before.reason()).isEqualTo(Reason.BEFORE_GOING_BACK);
        assertThat(before.wentTo()).contains(castle.at());
        prints(server, "Done (3.210s)! For help, type \"help\"");
        await(() -> state(server) == ServerState.ONLINE);
        backups.goBack(alex, server, before.id());
        waitForJob();
        assertThat(folders.read(server, "world/region/r.0.0.mca")).contains("a crater");
        assertThat(folders.read(server, "world/region/r.9.9.mca")).contains("new land");
        assertThat(folders.contains(server, "world/region/r.5.5.mca")).isFalse();
    }

    @Test
    void goingBackLeavesAServerOffThatWasOff() {
        ServerId server = onlineServer();
        Backup backup = backUp(server);
        control.stop(alex, server);
        await(() -> state(server) == ServerState.OFF);

        backups.goBack(alex, server, backup.id());

        assertThat(waitForJob().outcome()).isEqualTo(Outcome.DONE);
        assertThat(state(server)).isEqualTo(ServerState.OFF);
    }

    @Test
    void nobodyGoesBackToADamagedBackupAndTheNextOneHealsIt() {
        ServerId server = onlineServer();
        folders.write(server, "world/level.dat", "level");
        Backup backup = backUp(server);
        String level = nameOfContent("level");
        storage.kept.put(level, "lever".getBytes());

        // Nobody knows yet, but the server finds out before it changes anything.
        backups.goBack(alex, server, backup.id());
        folders.write(server, "world/level.dat", "newer");
        assertThat(waitForJob().problem()).contains(ErrorCode.BACKUP_DAMAGED);
        await(() -> state(server) == ServerState.STARTING);
        assertThat(folders.read(server, "world/level.dat")).contains("newer");

        tasks.run(alex, "check");
        JobEnd check = waitForJob();
        assertThat(check.problem()).contains(ErrorCode.BACKUPS_DAMAGED);
        assertThat(backups.one(alex, server, backup.id()).damaged()).isTrue();
        assertRefused(ErrorCode.BACKUP_DAMAGED, () -> backups.goBack(alex, server, backup.id()));
        assertThat(tasks.attention(alex)).extracting(Attention::problem)
                .contains(Optional.of(ErrorCode.BACKUPS_DAMAGED));

        prints(server, "Done (3.210s)! For help, type \"help\"");
        folders.write(server, "world/level.dat", "level");
        runtime.now = START.plusSeconds(60);
        backUp(server);
        assertThat(storage.kept.get(level)).isEqualTo("level".getBytes());
        assertThat(backups.one(alex, server, backup.id()).damaged()).isFalse();
        tasks.run(alex, "check");
        assertThat(waitForJob().outcome()).isEqualTo(Outcome.DONE);
        assertThat(tasks.attention(alex)).isEmpty();
    }

    @Test
    void aServerWithOnlyHalfOfItsFilesIsNotStarted() {
        ServerId server = onlineServer();
        folders.write(server, "world/level.dat", "level");
        Backup backup = backUp(server);
        folders.write(server, "world/level.dat", "newer");
        folders.breaksWhileFinishing = true;

        backups.goBack(alex, server, backup.id());

        assertThat(waitForJob().problem()).contains(ErrorCode.STOPPED_HALFWAY);
        assertThat(view.one(alex, server).status().problem()).contains(ErrorCode.STOPPED_HALFWAY);
        folders.breaksWhileFinishing = false;
        backups.goBack(alex, server, backup.id());
        assertThat(waitForJob().outcome()).isEqualTo(Outcome.DONE);
        await(() -> state(server) == ServerState.STARTING);
    }

    @Test
    void goingBackIsFinishedAfterChunkyardWasAway() throws Exception {
        ServerId server = onlineServer();
        folders.write(server, "world/level.dat", "level");
        Backup backup = backUp(server);
        folders.write(server, "world/level.dat", "newer");
        runtime.now = START.plusSeconds(60);
        var copying = new CountDownLatch(1);
        folders.beforeOpening = path -> {
            copying.countDown();
            waitFor(new CountDownLatch(1));
        };
        backups.goBack(alex, server, backup.id());
        copying.await();
        var firstRun = runtime.runs.get(server);

        stopChunkyard();
        folders.beforeOpening = path -> assertThat(runtime.runs.get(server)).isSameAs(firstRun);
        startChunkyard();

        await(() -> runtime.runs.get(server) != firstRun);
        assertThat(waitForJob().outcome()).isEqualTo(Outcome.DONE);
        assertThat(folders.read(server, "world/level.dat")).contains("level");
        assertThat(backups.list(alex, server)).extracting(Backup::reason)
                .containsExactly(Reason.BEFORE_GOING_BACK, Reason.ASKED);
    }

    @Test
    void aServerWaitsUntilGoingBackCanBeFinished() throws Exception {
        ServerId server = onlineServer();
        Backup backup = backUp(server);
        stopChunkyard();
        runtime.runs.get(server).end(RunEnd.FINISHED);
        jobs.add(new Job(new JobId(UUID.randomUUID()), JobKind.GO_BACK, Optional.of(server),
                Optional.of(backup.id().value()), Optional.of("alex"), START, Optional.empty()));
        storage.reachable = false;

        startChunkyard();

        await(() -> view.one(alex, server).status().problem().equals(Optional.of(ErrorCode.STOPPED_HALFWAY)));
        assertThat(waitForJob().problem()).contains(ErrorCode.BACKUPS_UNREACHABLE);
        storage.reachable = true;
        backups.goBack(alex, server, backup.id());
        assertThat(waitForJob().outcome()).isEqualTo(Outcome.DONE);
        await(() -> state(server) == ServerState.STARTING);
    }

    @Test
    void aBackupIsMadeAgainAfterChunkyardWasAway() throws Exception {
        ServerId server = onlineServer();
        var copying = new CountDownLatch(1);
        folders.beforeOpening = path -> {
            copying.countDown();
            waitFor(new CountDownLatch(1));
        };
        backups.backUp(alex, server);
        copying.await();

        stopChunkyard();
        assertThat(typed(server)).endsWith("save-on");
        folders.beforeOpening = path -> {
        };
        startChunkyard();
        prints(server, "There are 0 of a max of 20 players online: ");

        await(() -> jobs.unfinished().isEmpty());
        assertThat(backups.list(alex, server)).singleElement().matches(backup -> backup.reason() == Reason.ASKED);
        assertThat(state(server)).isEqualTo(ServerState.ONLINE);
    }

    @Test
    void theListSurvivesWithoutTheDatabase() throws Exception {
        ServerId server = onlineServer();
        folders.write(server, "world/data/odd\nname \\ 1", "odd");
        Backup backup = backUp(server);
        backups.rename(alex, server, backup.id(), Optional.of(" The castle is finished "));

        stopChunkyard();
        startChunkyard();

        Backup known = backups.one(alex, server, backup.id());
        assertThat(known).isEqualTo(backup.named(Optional.of("The castle is finished")));
        assertThat(unzip(server, known)).containsEntry("world/data/odd\nname \\ 1", "odd");
        assertThat(new String(storage.kept.get("servers/" + server + "/" + backup.id())))
                .contains("server-name One\n", "server-version 26.4.1\n");
    }

    @Test
    void theCleanUpOnlyDeletesWhatNoBackupNeeds() {
        ServerId server = onlineServer();
        folders.write(server, "world/level.dat", "shared");
        folders.write(server, "world/region/r.0.0.mca", "only in the first");
        Backup first = backUp(server);
        folders.write(server, "world/region/r.0.0.mca", "only in the second");
        Backup second = backUp(server);

        backups.delete(alex, server, first.id());
        assertRefused(ErrorCode.BACKUP_NOT_FOUND, () -> backups.one(alex, server, first.id()));
        tasks.run(alex, "clean-up");

        assertThat(waitForJob().result().bytes()).isEqualTo("only in the first".length());
        assertThat(unzip(server, second)).containsEntry("world/level.dat", "shared")
                .containsEntry("world/region/r.0.0.mca", "only in the second");
    }

    @Test
    void theCleanUpDeletesNothingWhenABackupMakesNoSense() {
        ServerId server = onlineServer();
        Backup backup = backUp(server);
        storage.kept.put("servers/" + server + "/" + backup.id(), "gibberish".getBytes());
        int contents = storage.list("files/").size();

        tasks.run(alex, "clean-up");

        assertThat(waitForJob().problem()).contains(ErrorCode.BACKUP_DAMAGED);
        assertThat(storage.list("files/")).hasSize(contents);
    }

    @Test
    void backupsAreMadeEveryTwoHoursAndOnlyIfSomebodyPlayed() {
        ServerId server = onlineServer();
        assertThat(backUpTask().next()).isEmpty();
        timetable.startDue();
        assertThat(jobs.ended(10)).isEmpty();

        prints(server, "mika joined the game");
        await(() -> backUpTask().next().isPresent());
        timetable.startDue();
        waitForJob();
        assertThat(backups.list(alex, server)).singleElement()
                .matches(backup -> backup.reason() == Reason.PLAYED && backup.playing() == 1);
        assertThat(backUpTask().next()).contains(START.plus(Duration.ofHours(2)));

        runtime.now = START.plus(Duration.ofMinutes(30));
        prints(server, "mika left the game");
        await(() -> view.one(alex, server).status().players().isEmpty());
        timetable.startDue();
        assertThat(backups.list(alex, server)).hasSize(1);

        runtime.now = START.plus(Duration.ofHours(2));
        timetable.startDue();
        waitForJob();
        assertThat(backups.list(alex, server)).hasSize(2);
        assertThat(backUpTask().next()).isEmpty();

        assertThat(backups.backUpEvery(alex, 6).hours()).isEqualTo(6);
        assertRefused(ErrorCode.INTERVAL_INVALID, () -> backups.backUpEvery(alex, 0));
    }

    @Test
    void theFirstBackupIsMadeAsSoonAsSomebodyPlays() {
        ServerId server = onlineServer();
        timeMoves = true;
        prints(server, "mika joined the game");
        await(() -> !view.one(alex, server).status().players().isEmpty());

        timetable.startDue();

        assertThat(waitForJob().outcome()).isEqualTo(Outcome.DONE);
        assertThat(backups.list(alex, server)).hasSize(1);
    }

    @Test
    void aFailedBackupNeedsSomebodyAndIsTriedAgain() {
        ServerId server = onlineServer();
        prints(server, "mika joined the game");
        await(() -> backUpTask().next().isPresent());
        storage.reachable = false;

        timetable.startDue();

        assertThat(waitForJob().problem()).contains(ErrorCode.BACKUPS_UNREACHABLE);
        assertThat(typed(server)).endsWith("save-on");
        assertThat(tasks.attention(alex)).singleElement().matches(attention -> attention.kind() == Kind.TASK_FAILED
                && attention.problem().equals(Optional.of(ErrorCode.BACKUPS_UNREACHABLE)));
        assertThat(backUpTask().next()).contains(START.plus(Duration.ofMinutes(30)));

        storage.reachable = true;
        runtime.now = START.plus(Duration.ofMinutes(30));
        timetable.startDue();
        waitForJob();
        assertThat(tasks.attention(alex)).isEmpty();
    }

    @Test
    void aServerThatDoesNotSaveIsNotCopied() {
        ServerId server = onlineServer();
        runtime.serversHang(true);

        backups.backUp(alex, server);

        assertThat(waitForJob().problem()).contains(ErrorCode.SERVER_NOT_SAVING);
        assertThat(backups.list(alex, server)).isEmpty();
        assertThat(typed(server)).endsWith("save-on");
    }

    @Test
    void nightlyTasksThatWereMissedRunAsSoonAsPossible() {
        ServerId server = onlineServer();
        backUp(server);
        assertThat(task("clean-up").next()).contains(Instant.parse("2026-12-30T04:00:00Z"));
        assertThat(task("check").next()).contains(Instant.parse("2027-01-03T05:00:00Z"));
        timetable.startDue();
        assertThat(jobs.ended(10)).hasSize(1);

        // One after the other, because both are about the backups of all servers.
        runtime.now = Instant.parse("2027-01-04T10:00:00Z");
        timetable.startDue();
        waitForJob();
        timetable.startDue();
        waitForJob();
        assertThat(jobs.ended(10)).extracting(Job::kind)
                .containsExactly(JobKind.CHECK, JobKind.CLEAN_UP, JobKind.BACK_UP);

        assertThat(task("clean-up").next()).contains(Instant.parse("2027-01-05T04:00:00Z"));
        assertThat(task("check").next()).contains(Instant.parse("2027-01-10T05:00:00Z"));
    }

    @Test
    void aJobThatIsStoppedChangesNothing() throws Exception {
        ServerId server = onlineServer();
        folders.write(server, "world/level.dat", "level");
        var reading = new CountDownLatch(1);
        var goOn = new CountDownLatch(1);
        folders.beforeOpening = path -> {
            reading.countDown();
            waitFor(goOn);
        };
        JobNow job = backups.backUp(alex, server);
        reading.await();

        tasks.stop(alex, job.job().id());
        goOn.countDown();

        assertThat(waitForJob().outcome()).isEqualTo(Outcome.STOPPED);
        assertThat(backups.list(alex, server)).isEmpty();
        assertThat(typed(server)).endsWith("save-on");
    }

    @Test
    void backupsBesideTheWorldsNeedSomebody() {
        storage.besideWorlds = true;
        assertThat(tasks.attention(alex)).isEmpty();

        onlineServer();

        assertThat(tasks.attention(alex)).extracting(Attention::kind).containsExactly(Kind.BACKUPS_BESIDE_WORLDS);
    }

    @Test
    void onlyAnAdminGetsToTheBackups() {
        ServerId server = onlineServer();
        Backup backup = backUp(server);

        assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> backups.list(robin, server));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> backups.one(robin, server, backup.id()));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> backups.backUp(robin, server));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> backups.goBack(robin, server, backup.id()));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> backups.rename(robin, server, backup.id(), Optional.empty()));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> backups.delete(robin, server, backup.id()));
        assertRefused(ErrorCode.ADMIN_ONLY,
                () -> backups.download(robin, server, backup.id(), new ByteArrayOutputStream()));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> backups.settings(robin));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> backups.backUpEvery(robin, 1));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> tasks.run(robin, "check"));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> tasks.stop(robin, new JobId(UUID.randomUUID())));
        assertThat(tasks.list(robin)).isEmpty();
        assertThat(tasks.jobs(robin)).isEmpty();
        assertThat(tasks.attention(robin)).isEmpty();
    }

    @Test
    void aBackupOnlyBelongsToItsOwnServer() {
        ServerId one = onlineServer();
        ServerId two = onlineServer();
        Backup backup = backUp(one);

        assertRefused(ErrorCode.BACKUP_NOT_FOUND, () -> backups.goBack(alex, two, backup.id()));
        assertRefused(ErrorCode.BACKUP_NOT_FOUND, () -> backups.delete(alex, two, backup.id()));
        assertRefused(ErrorCode.BACKUP_NAME_INVALID,
                () -> backups.rename(alex, one, backup.id(), Optional.of("two\nlines")));
        assertRefused(ErrorCode.TASK_NOT_FOUND, () -> tasks.run(alex, "made-up"));
    }

    private ServerId onlineServer() {
        ServerId server = create.create(alex, new NewServer("One", ServerKind.VANILLA, Optional.empty(), OptionalInt.empty(), true,
                        true))
                .server().id();
        await(() -> state(server) == ServerState.STARTING);
        prints(server, "Done (3.210s)! For help, type \"help\"");
        await(() -> state(server) == ServerState.ONLINE);
        return server;
    }

    private Backup backUp(ServerId server) {
        Set<BackupId> before = backups.list(alex, server).stream().map(Backup::id).collect(Collectors.toSet());
        backups.backUp(alex, server);
        assertThat(waitForJob()).matches(end -> end.outcome() == Outcome.DONE);
        return backups.list(alex, server).stream().filter(backup -> !before.contains(backup.id())).findFirst().orElseThrow();
    }

    private JobEnd waitForJob() {
        await(() -> jobs.unfinished().isEmpty() && tasks.jobs(alex).stream().allMatch(now -> now.job().end().isPresent()));
        return lastJob().end().orElseThrow();
    }

    private Job lastJob() {
        return jobs.ended(1).getFirst();
    }

    private ScheduledTask backUpTask() {
        return tasks.list(alex).getFirst();
    }

    private ScheduledTask task(String id) {
        return tasks.list(alex).stream().filter(task -> task.id().equals(id)).findFirst().orElseThrow();
    }

    private Map<String, String> unzip(ServerId server, Backup backup) {
        Map<String, String> files = new HashMap<>();
        try {
            var zipped = new ByteArrayOutputStream();
            backups.download(alex, server, backup.id(), zipped);
            var zip = new ZipInputStream(new ByteArrayInputStream(zipped.toByteArray()));
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                files.put(entry.getName(), new String(zip.readAllBytes()));
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return files;
    }

    private String nameOfContent(String content) {
        return storage.kept.entrySet().stream()
                .filter(kept -> kept.getKey().startsWith("files/") && new String(kept.getValue()).equals(content))
                .findFirst().orElseThrow().getKey();
    }

    private ServerState state(ServerId server) {
        return view.one(alex, server).status().state();
    }

    private List<String> typed(ServerId server) {
        return List.copyOf(runtime.runs.get(server).typed);
    }

    private void prints(ServerId server, String text) {
        runtime.runs.get(server).prints("[12:00:01] [Server thread/INFO]: " + text);
    }

    private static void waitFor(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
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

    private static final class InMemorySettings implements Settings {

        private final Map<String, String> values = new HashMap<>();

        @Override
        public Optional<String> get(String name) {
            return Optional.ofNullable(values.get(name));
        }

        @Override
        public void set(String name, String value) {
            values.put(name, value);
        }
    }
}
