package chunkyard.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;

import chunkyard.core.account.AccessBook;
import chunkyard.core.account.AccountId;
import chunkyard.core.account.Actor;
import chunkyard.core.account.InMemoryHelpers;
import chunkyard.core.activity.Diary;
import chunkyard.core.activity.InMemoryActivities;
import chunkyard.core.player.PlayerId;
import chunkyard.core.player.Profile;
import chunkyard.core.player.port.PlayerFiles;
import chunkyard.core.player.port.PlayerNotes;
import chunkyard.core.player.port.Profiles;
import chunkyard.core.server.ControlServer;
import chunkyard.core.server.CreateServer;
import chunkyard.core.server.FakeReleases;
import chunkyard.core.server.FakeRuntime;
import chunkyard.core.server.FakeSoftware;
import chunkyard.core.server.InMemoryFolders;
import chunkyard.core.server.InMemoryServers;
import chunkyard.core.server.LogLines;
import chunkyard.core.server.NewServer;
import chunkyard.core.server.QuickFleet;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.StartChanges;
import chunkyard.core.server.port.ServerControl;

/** Servers that people play on, without Minecraft. They understand the commands that change who may do what. */
public final class Playground implements AutoCloseable {

    public static final Instant START = Instant.parse("2026-12-29T12:00:00Z");
    public static final Profile MIKA = new Profile(new PlayerId(new UUID(0, 1)), "Mika");
    public static final Profile SOFIE = new Profile(new PlayerId(new UUID(0, 2)), "sofie");

    public final Actor alex = new Actor(new AccountId(UUID.randomUUID()), "alex", true);
    public final Actor robin = new Actor(new AccountId(UUID.randomUUID()), "robin", false);

    public final FakeRuntime runtime = new FakeRuntime();
    public final InMemoryFolders folders = new InMemoryFolders();
    public final ServerProperties properties = new ServerProperties(folders);
    public final Files files = new Files();
    public final Notes notes = new Notes();
    public final Control control = new Control();
    /** How many people the server misses when it reads its allowlist the next time. */
    public final AtomicInteger forgotten = new AtomicInteger();
    public final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    public final FakeReleases releases = new FakeReleases();
    public final ServerPrograms programs = new ServerPrograms(releases,
            List.of(new FakeSoftware(ServerKind.PAPER), new FakeSoftware(ServerKind.FABRIC),
                    new FakeSoftware(ServerKind.NEOFORGE), new FakeSoftware(ServerKind.FORGE)), folders, () -> runtime.now);
    public final InMemoryServers servers = new InMemoryServers();
    public final InMemoryActivities activities = new InMemoryActivities();
    public final Diary diary = new Diary(activities, () -> runtime.now);
    public final AccessBook access = new AccessBook(new InMemoryHelpers());
    public final ServerFleet fleet;
    public final CreateServer create;
    public final ControlServer controlServer;

    public Playground() {
        this(_ -> StartChanges.NONE);
    }

    /** @param changes is asked before there are any servers */
    public Playground(Function<Playground, StartChanges> changes) {
        runtime.now = START;
        fleet = QuickFleet.of(servers, runtime, folders, programs, changes.apply(this), threads,
                () -> runtime.now);
        create = new CreateServer(fleet, runtime, programs, diary, () -> runtime.now);
        controlServer = new ControlServer(fleet, diary);
        var gameRules = runtime.answers;
        runtime.answers = (server, line) -> {
            obey(server, line.split(" ", 3));
            if (line.equals("whitelist list")) {
                int known = files.allowed(server).size() - forgotten.getAndSet(0);
                return Optional.of(known == 0 ? "There are no whitelisted players"
                        : "There are " + known + " whitelisted player(s)");
            }
            return gameRules.apply(server, line);
        };
        fleet.resume(Set.of());
    }

    private void obey(ServerId server, String[] words) {
        switch (words[0]) {
            case "op" -> files.operators.put(server, List.of(new PlayerFiles.Operator(named(words[1]), 4)));
            case "deop" -> files.operators.put(server, List.of());
            case "ban" -> files.banned.put(server, List.of(
                    new PlayerFiles.Banned(named(words[1]), words.length > 2 ? words[2] : "", runtime.now)));
            case "pardon" -> files.banned.put(server, List.of());
            case "kick" -> runtime.runs.get(server).prints(LogLines.info(words[1] + " left the game"));
            default -> {
            }
        }
    }

    private static Profile named(String name) {
        return List.of(MIKA, SOFIE).stream().filter(profile -> profile.name().equals(name)).findFirst().orElseThrow();
    }

    public ServerId newServer(String version) {
        return newServer(ServerKind.VANILLA, version);
    }

    public ServerId newServer(ServerKind kind, String version) {
        ServerId server = create.create(alex,
                new NewServer("One", kind, Optional.of(version), OptionalInt.empty(), true, true)).server().id();
        await(() -> state(server) == ServerState.STARTING);
        return server;
    }

    public ServerId onlineServer(String version) {
        ServerId server = newServer(version);
        getOnline(server);
        return server;
    }

    public void getOnline(ServerId server) {
        await(() -> state(server) == ServerState.STARTING);
        printLine(server, LogLines.DONE);
        await(() -> state(server) == ServerState.ONLINE);
    }

    public ServerId stoppedServer(String version) {
        ServerId server = onlineServer(version);
        stop(server);
        return server;
    }

    public void stop(ServerId server) {
        controlServer.stop(alex, server);
        await(() -> state(server) == ServerState.OFF);
    }

    public void restart(ServerId server) {
        controlServer.restart(alex, server);
        await(() -> state(server) != ServerState.ONLINE && state(server) != ServerState.STOPPING);
        getOnline(server);
    }

    /** Does not wait until it is online. */
    public void letStart(ServerId server) {
        controlServer.start(alex, server);
        await(() -> state(server) == ServerState.STARTING);
    }

    public void start(ServerId server) {
        controlServer.start(alex, server);
        getOnline(server);
    }

    public ServerState state(ServerId server) {
        return fleet.now(server).status().state();
    }

    public void print(ServerId server, String text) {
        printLine(server, LogLines.info(text));
    }

    /** What a server prints can show a moment before all of it is written down, so this waits for the end of that. */
    private void printLine(ServerId server, String line) {
        FakeRuntime.Run run = runtime.runs.get(server);
        run.prints(line);
        await(run::isHeard);
    }

    public List<String> typed(ServerId server) {
        return List.copyOf(runtime.runs.get(server).typed);
    }

    public static void await(BooleanSupplier condition) {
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

    public static void assertRefused(ErrorCode code, ThrowingCallable request) {
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(request)
                .extracting(ChunkyardException::code).isEqualTo(code);
    }


    @Override
    public void close() {
        threads.shutdownNow();
    }

    /** Writes down what it was asked for, and does what it was asked with operators. */
    public final class Control implements ServerControl {

        public final List<String> changes = new CopyOnWriteArrayList<>();

        @Override
        public void change(Access server, String setting, Object value) {
            changes.add(setting + "=" + value + " as " + value.getClass().getSimpleName());
            if (setting.equals("max_players")) {
                folders.write(server.server(), "server.properties",
                        folders.read(server.server(), "server.properties").orElseThrow() + "\nmax-players=" + value);
            }
        }

        @Override
        public void makeOperator(Access server, UUID player, String name, int level) {
            files.operators.put(server.server(),
                    List.of(new PlayerFiles.Operator(new Profile(new PlayerId(player), name), level)));
        }

        @Override
        public void removeOperator(Access server, UUID player, String name) {
            files.operators.put(server.server(), List.of());
        }
    }

    /** Mojang only knows two people. */
    public static final class Everybody implements Profiles {

        @Override
        public Optional<Profile> find(String name) {
            return List.of(MIKA, SOFIE).stream().filter(profile -> profile.name().equalsIgnoreCase(name)).findFirst();
        }

        @Override
        public Optional<byte[]> skin(String name) {
            return find(name).map(profile -> new byte[] {1});
        }
    }

    public static final class Files implements PlayerFiles {

        public final Map<ServerId, List<Profile>> allowed = new ConcurrentHashMap<>();
        public final Map<ServerId, List<Operator>> operators = new ConcurrentHashMap<>();
        public final Map<ServerId, List<Banned>> banned = new ConcurrentHashMap<>();
        public final Map<ServerId, List<Profile>> recent = new ConcurrentHashMap<>();

        @Override
        public List<Profile> allowed(ServerId server) {
            return allowed.getOrDefault(server, List.of());
        }

        @Override
        public void setAllowed(ServerId server, List<Profile> people) {
            allowed.put(server, List.copyOf(people));
        }

        @Override
        public List<Operator> operators(ServerId server) {
            return operators.getOrDefault(server, List.of());
        }

        @Override
        public void setOperators(ServerId server, List<Operator> people) {
            operators.put(server, List.copyOf(people));
        }

        @Override
        public List<Banned> banned(ServerId server) {
            return banned.getOrDefault(server, List.of());
        }

        @Override
        public void setBanned(ServerId server, List<Banned> people) {
            banned.put(server, List.copyOf(people));
        }

        @Override
        public List<Profile> recent(ServerId server) {
            return recent.getOrDefault(server, List.of());
        }
    }

    public static final class Notes implements PlayerNotes {

        private final Map<ServerId, Map<PlayerId, Note>> notes = new HashMap<>();

        @Override
        public synchronized List<Note> of(ServerId server) {
            return List.copyOf(notes.getOrDefault(server, Map.of()).values());
        }

        @Override
        public synchronized void seen(ServerId server, Profile who, Instant at) {
            put(server, new Note(who, Optional.of(at), find(server, who).flatMap(Note::bannedUntil)));
        }

        @Override
        public synchronized void bannedUntil(ServerId server, Profile who, Optional<Instant> end) {
            put(server, new Note(who, find(server, who).flatMap(Note::lastSeen), end));
        }

        @Override
        public synchronized List<BanEnd> endingBefore(Instant time) {
            List<BanEnd> ends = new ArrayList<>();
            notes.forEach((server, people) -> people.values().stream()
                    .filter(note -> note.bannedUntil().filter(end -> !end.isAfter(time)).isPresent())
                    .forEach(note -> ends.add(new BanEnd(server, note.profile().id()))));
            return ends;
        }

        private Optional<Note> find(ServerId server, Profile who) {
            return Optional.ofNullable(notes.getOrDefault(server, Map.of()).get(who.id()));
        }

        private void put(ServerId server, Note note) {
            notes.computeIfAbsent(server, id -> new HashMap<>()).put(note.profile().id(), note);
        }
    }
}
