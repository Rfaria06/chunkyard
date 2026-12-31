package chunkyard.core.server;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.stream.Stream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.ServerRuntime;

/** Its servers only know how to stop and to save. A test says what else they print and how else they end. */
public final class FakeRuntime implements ServerRuntime {

    public final Map<ServerId, Run> runs = new ConcurrentHashMap<>();
    final Set<Integer> portsOfOtherPrograms = new HashSet<>();
    int memory = 16_000;
    boolean reachable = true;
    volatile boolean serversHang;
    /** What a server prints when somebody types something. It has one answer for everything about game rules. */
    public BiFunction<ServerId, String, Optional<String>> answers = (server, line) -> line.startsWith("gamerule ")
            ? Optional.of("Game rule " + line.split(" ")[1] + " is currently set to true")
            : Optional.empty();
    /** When everything is printed. */
    public volatile Instant now = Instant.EPOCH;

    public void serversHang(boolean hang) {
        serversHang = hang;
    }

    public void goAway() {
        reachable = false;
    }

    @Override
    public int memory() {
        requireReachable();
        return memory;
    }

    @Override
    public int cores() {
        return 8;
    }

    /** What every server has used until now. */
    public volatile Usage usage = new Usage(Duration.ZERO, Duration.ZERO, List.of(), 0, 1);

    @Override
    public Usage usage(ServerId server) {
        requireReachable();
        return usage;
    }

    @Override
    public boolean isRunning(ServerId server) {
        requireReachable();
        return runs.containsKey(server) && runs.get(server).end() == null;
    }

    @Override
    public void start(Launch launch, IntConsumer progress) {
        requireReachable();
        if (portsOfOtherPrograms.contains(launch.port())) {
            throw new ChunkyardException(ErrorCode.PORT_TAKEN);
        }
        progress.accept(100);
        runs.put(launch.server(), new Run(launch, () -> now));
    }

    /** Every installer behaves like this one. */
    public volatile Installer installer = (launch, output) -> RunEnd.FINISHED;

    public interface Installer {
        RunEnd run(Launch launch, Consumer<String> output);
    }

    @Override
    public RunEnd install(Launch launch, IntConsumer progress, Consumer<String> output) {
        requireReachable();
        return installer.run(launch, output);
    }

    @Override
    public void stop(ServerId server, Duration patience) {
        runs.get(server).end(RunEnd.FINISHED);
    }

    @Override
    public void forget(ServerId server) {
        requireReachable();
        if (isRunning(server)) {
            throw new ChunkyardException(ErrorCode.RUNTIME_REFUSED);
        }
        runs.remove(server);
    }

    @Override
    public void type(ServerId server, String lines) {
        lines.lines().forEach(line -> typeLine(server, line));
    }

    /** Does the same for every dimension, and for plugins as well as without them. */
    private void typeLine(ServerId server, String typed) {
        runs.get(server).typed.add(typed);
        String line = typed.replaceFirst("^minecraft:", "").replaceFirst("^execute in \\S+ run ", "");
        answers.apply(server, line).ifPresent(answer -> runs.get(server).prints(LogLines.info(answer)));
        if (line.equals("save-all flush") && !serversHang) {
            runs.get(server).prints(LogLines.info("Saved the game"));
        }
        if (line.equals("stop") && !serversHang) {
            runs.get(server).end(RunEnd.FINISHED);
        }
    }

    @Override
    public Connection connect(ServerId server, int port) {
        throw new UnsupportedOperationException("Tests use a FakeControl");
    }

    @Override
    public RunEnd follow(ServerId server, BiConsumer<Instant, String> output) throws InterruptedException {
        requireReachable();
        Run run = runs.get(server);
        return run == null ? RunEnd.FINISHED : run.follow(output);
    }

    private void requireReachable() {
        if (!reachable) {
            throw new ChunkyardException(ErrorCode.SERVERS_CANNOT_RUN);
        }
    }

    public static final class Run {

        final Launch launch;
        public final List<String> typed = Collections.synchronizedList(new ArrayList<>());
        private final List<Printed> printed = new ArrayList<>();
        private final InstantSource clock;
        private int heard;
        private RunEnd end;

        Run(Launch launch, InstantSource clock) {
            this.launch = launch;
            this.clock = clock;
        }

        public synchronized void prints(String... lines) {
            // The time belongs to a line, as with a real server. Whoever reads it can be late, or read it once more.
            Instant at = clock.instant();
            Stream.of(lines).map(line -> new Printed(at, line)).forEach(printed::add);
            notifyAll();
        }

        public synchronized void end(RunEnd how) {
            end = how;
            notifyAll();
        }

        synchronized RunEnd end() {
            return end;
        }

        /** Whether everything that was printed until now has had its effect. */
        public synchronized boolean isHeard() {
            return heard == printed.size();
        }

        private RunEnd follow(BiConsumer<Instant, String> output) throws InterruptedException {
            for (int next = 0;; next++) {
                Printed line;
                synchronized (this) {
                    while (next == printed.size() && end == null) {
                        wait();
                    }
                    if (next == printed.size()) {
                        return end;
                    }
                    line = printed.get(next);
                }
                output.accept(line.at(), line.text());
                synchronized (this) {
                    heard = Math.max(heard, next + 1);
                }
            }
        }

        private record Printed(Instant at, String text) {
        }
    }
}
