package chunkyard.core.server;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;

import chunkyard.core.ChunkyardException;
import chunkyard.core.server.port.ServerRuntime;

/** Finds out how well every server that is online runs, and tells {@link ServerFleet}. */
public final class HealthWatch {

    private static final Logger LOG = System.getLogger(HealthWatch.class.getName());
    private static final String QUESTION = "time query gametime";
    private static final Pattern ANSWER = Pattern.compile("The (?:game )?time is (\\d+)(?: tick\\(s\\))?");
    /** For how long it is worth asking after a server has said that it cannot keep up. */
    private static final Duration AFTER_A_COMPLAINT = Duration.ofSeconds(90);

    private final ServerFleet fleet;
    private final ServerRuntime runtime;
    private final Executor threads;
    private final InstantSource clock;
    private final Map<ServerId, Watched> watched = new ConcurrentHashMap<>();
    /** Who has not answered since the last time. */
    private final Set<ServerId> busy = ConcurrentHashMap.newKeySet();

    /** @param threads runs every task on a thread of its own, as a server that is in trouble takes its time to answer */
    public HealthWatch(ServerFleet fleet, ServerRuntime runtime, Executor threads, InstantSource clock) {
        this.fleet = fleet;
        this.runtime = runtime;
        this.threads = threads;
        this.clock = clock;
    }

    /** Looks at all of them again and again, until the thread is interrupted. */
    public void run(Duration pause) throws InterruptedException {
        while (true) {
            look();
            Thread.sleep(pause);
        }
    }

    /** Returns before it is done. */
    public void look() {
        for (ServerNow now : fleet.all()) {
            ServerId id = now.server().id();
            if (now.status().state() != ServerState.ONLINE) {
                watched.remove(id);
            } else if (busy.add(id)) {
                threads.execute(() -> {
                    try {
                        look(now);
                    } catch (ChunkyardException e) {
                        // It has probably just ended.
                        LOG.log(Level.DEBUG, "Could not find out how well " + now.server().name() + " runs", e);
                    } finally {
                        busy.remove(id);
                    }
                });
            }
        }
    }

    private void look(ServerNow now) {
        ServerId id = now.server().id();
        int run = fleet.run(id);
        HealthMeter meter = watched.compute(id, (_, known) ->
                known != null && known.run() == run ? known : new Watched(run, new HealthMeter(runtime.cores()))).meter();
        meter.used(runtime.usage(id));
        if (now.status().paused() || !(meter.isBusy() || meter.isSlow() || hasComplained(id))) {
            // Every question ends up in the log of the server, so one that is fine is left alone.
            meter.forgetTime();
        } else {
            askForTheTime(id).ifPresent(moment -> meter.isAt(clock.instant(), moment));
        }
        meter.health().ifPresent(health -> fleet.report(id, run, health, clock.instant()));
    }

    private boolean hasComplained(ServerId id) {
        Instant before = clock.instant().minus(AFTER_A_COMPLAINT);
        return fleet.lastComplaint(id).filter(before::isBefore).isPresent();
    }

    private Optional<Long> askForTheTime(ServerId id) {
        try {
            var answer = ANSWER.matcher(fleet.ask(id, List.of(QUESTION), ANSWER).getFirst());
            return answer.matches() ? Optional.of(Long.valueOf(answer.group(1))) : Optional.empty();
        } catch (ChunkyardException e) {
            LOG.log(Level.DEBUG, "A server did not say what time it is", e);
            return Optional.empty();
        }
    }

    /** @param run a server that was started again has a new past */
    private record Watched(int run, HealthMeter meter) {
    }
}
