package chunkyard.bootstrap;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

import org.jboss.logging.Logger;

import chunkyard.core.activity.Chronicle;
import chunkyard.core.backup.Timetable;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobRunner;
import chunkyard.core.player.PlayerBook;
import chunkyard.core.server.FriendVersions;
import chunkyard.core.server.HealthWatch;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.setting.GameRules;
import io.quarkus.runtime.StartupEvent;

/** Everything that goes on without a request, from the start of Chunkyard to its end. */
@Singleton
class Background {

    private static final Logger LOG = Logger.getLogger(Background.class);
    private static final Duration BETWEEN_LOOKS = Duration.ofMinutes(1);
    private static final Duration BETWEEN_MEASUREMENTS = Duration.ofSeconds(15);
    /** Long enough to tell a server that it can save its world again. */
    private static final Duration LAST_WORDS = Duration.ofSeconds(8);

    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();

    ExecutorService threads() {
        return threads;
    }

    void start(@Observes StartupEvent started, ServerFleet fleet, PlayerBook players, GameRules rules, JobRunner runner,
            Timetable timetable, FriendVersions versions, HealthWatch health, Chronicle chronicle) {
        fleet.listen(players);
        fleet.listen(rules);
        fleet.listen(versions);
        fleet.listen(chronicle);
        runner.watch(chronicle);
        fleet.resume(Stream.of(JobKind.GO_BACK, JobKind.ARCHIVE, JobKind.DELETE_SERVER)
                .flatMap(kind -> runner.unfinished(kind).stream()).collect(Collectors.toSet()));
        runner.resume();
        goOn(() -> timetable.run(BETWEEN_LOOKS));
        goOn(() -> players.run(BETWEEN_LOOKS));
        goOn(() -> health.run(BETWEEN_MEASUREMENTS));
    }

    private void goOn(Work work) {
        threads.execute(() -> {
            try {
                work.run();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    /** The threads end, and the servers go on. */
    @PreDestroy
    void stop() throws InterruptedException {
        threads.shutdownNow();
        if (!threads.awaitTermination(LAST_WORDS.toMillis(), TimeUnit.MILLISECONDS)) {
            LOG.warn("Not everything in the background has ended in time");
        }
    }

    @FunctionalInterface
    private interface Work {
        void run() throws InterruptedException;
    }
}
