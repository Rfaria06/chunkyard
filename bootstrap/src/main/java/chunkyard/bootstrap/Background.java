package chunkyard.bootstrap;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

import org.jboss.logging.Logger;

import chunkyard.core.backup.Timetable;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobRunner;
import chunkyard.core.server.ServerFleet;
import io.quarkus.runtime.StartupEvent;

/** Everything that goes on without a request, from the start of Chunkyard to its end. */
@Singleton
class Background {

    private static final Logger LOG = Logger.getLogger(Background.class);
    private static final Duration BETWEEN_LOOKS_AT_THE_TIMETABLE = Duration.ofMinutes(1);
    /** Long enough to tell a server that it can save its world again. */
    private static final Duration LAST_WORDS = Duration.ofSeconds(8);

    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();

    ExecutorService threads() {
        return threads;
    }

    void start(@Observes StartupEvent started, ServerFleet fleet, JobRunner runner, Timetable timetable) {
        fleet.resume(runner.unfinished(JobKind.GO_BACK));
        runner.resume();
        threads.execute(() -> {
            try {
                timetable.run(BETWEEN_LOOKS_AT_THE_TIMETABLE);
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
}
