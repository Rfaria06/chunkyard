package chunkyard.core.server;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.IntConsumer;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.ServerRuntime;

/** Its servers only know the command "stop". A test says what they print and how else they end. */
final class FakeRuntime implements ServerRuntime {

    final Map<ServerId, Run> runs = new ConcurrentHashMap<>();
    final Set<Integer> portsOfOtherPrograms = new HashSet<>();
    int memory = 16_000;
    boolean reachable = true;
    boolean serversHang;

    @Override
    public int memory() {
        requireReachable();
        return memory;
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
        runs.put(launch.server(), new Run(launch));
    }

    @Override
    public void stop(ServerId server, Duration patience) {
        runs.get(server).end(RunEnd.FINISHED);
    }

    @Override
    public void type(ServerId server, String line) {
        runs.get(server).typed.add(line);
        if (line.equals("stop") && !serversHang) {
            runs.get(server).end(RunEnd.FINISHED);
        }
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

    static final class Run {

        final Launch launch;
        final List<String> typed = Collections.synchronizedList(new ArrayList<>());
        private final List<String> printed = new ArrayList<>();
        private RunEnd end;

        Run(Launch launch) {
            this.launch = launch;
        }

        synchronized void prints(String... lines) {
            printed.addAll(List.of(lines));
            notifyAll();
        }

        synchronized void end(RunEnd how) {
            end = how;
            notifyAll();
        }

        synchronized RunEnd end() {
            return end;
        }

        private RunEnd follow(BiConsumer<Instant, String> output) throws InterruptedException {
            for (int next = 0;; next++) {
                String line;
                synchronized (this) {
                    while (next == printed.size() && end == null) {
                        wait();
                    }
                    if (next == printed.size()) {
                        return end;
                    }
                    line = printed.get(next);
                }
                output.accept(Instant.EPOCH, line);
            }
        }
    }
}
