package chunkyard.adapter.rest;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.sse.OutboundSseEvent;
import jakarta.ws.rs.sse.Sse;
import jakarta.ws.rs.sse.SseEventSink;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import chunkyard.adapter.rest.ActivityResource.ActivityView;
import chunkyard.core.activity.Activity;
import chunkyard.core.activity.ViewActivity;
import chunkyard.core.backup.ManageTasks;
import chunkyard.core.job.JobNow;
import chunkyard.core.server.LogLine;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.ServerWatcher;
import chunkyard.core.server.ViewServers;
import io.smallrye.common.annotation.RunOnVirtualThread;

/**
 * Tells the web app what happens, so that it never has to ask again and again. Every open page has one stream, and
 * the stream has a thread of its own, which waits for the next event and sends it.
 */
@Path("/api/v1/events")
class EventsResource {

    /** Afterwards the browser connects again by itself, and it is checked again whether the person is signed in. */
    private static final Duration LIFETIME = Duration.ofMinutes(10);
    /** Without a sign of life, proxies close a connection, and nobody notices that a browser is gone. */
    private static final Duration SILENCE = Duration.ofSeconds(20);
    private static final int MOST_WAITING = 5000;

    private final ViewServers viewServers;
    private final ManageTasks tasks;
    private final ViewActivity activity;
    private final CurrentActor actor;
    private final Addresses addresses;

    EventsResource(ViewServers viewServers, ManageTasks tasks, ViewActivity activity, CurrentActor actor,
            Addresses addresses) {
        this.viewServers = viewServers;
        this.tasks = tasks;
        this.activity = activity;
        this.actor = actor;
        this.addresses = addresses;
    }

    @GET
    @Produces(MediaType.SERVER_SENT_EVENTS)
    @RunOnVirtualThread
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = MediaType.SERVER_SENT_EVENTS))
    @Operation(operationId = "watchEvents", summary = "Live events, as a stream of server-sent events",
            description = """
                    Sends every server you may see as an event named "server", and again whenever it changes. One that is \
                    archived, deleted or not yours to see anymore is named in an event "gone". Does the same for running \
                    jobs with events named "job", the last of which says how the job ended. What somebody has just done \
                    is an event named "activity", like in the list of all activity. With \
                    `console`, also the newest lines of that server's console as one event named "console", and every \
                    new line as an event named "line".""")
    public void watch(@QueryParam("console") UUID console, @Context SseEventSink browser, @Context Sse sse)
            throws InterruptedException, IOException {
        Waiting waiting = new Waiting(sse);
        Runnable stop = viewServers.watch(actor.get(), Optional.ofNullable(console).map(ServerId::new), waiting);
        Runnable stopJobs = tasks.watch(actor.get(), waiting::changed);
        Runnable stopActivity = activity.watch(actor.get(), waiting::happened);
        try (browser) {
            Instant end = Instant.now().plus(LIFETIME);
            while (!browser.isClosed() && !waiting.tooMany() && Instant.now().isBefore(end)) {
                browser.send(waiting.next()).toCompletableFuture().join();
            }
        } finally {
            stopActivity.run();
            stopJobs.run();
            stop.run();
        }
    }

    /** Events arrive on the threads of the servers and are only put into words on the thread of the stream. */
    private final class Waiting implements ServerWatcher {

        private final Sse sse;
        private final BlockingQueue<Supplier<OutboundSseEvent>> events = new LinkedBlockingQueue<>(MOST_WAITING);
        private volatile boolean tooMany;

        Waiting(Sse sse) {
            this.sse = sse;
        }

        OutboundSseEvent next() throws InterruptedException {
            Supplier<OutboundSseEvent> event = events.poll(SILENCE.toSeconds(), TimeUnit.SECONDS);
            return event == null ? sse.newEventBuilder().comment("still here").build() : event.get();
        }

        /** A browser that cannot keep up starts over with a new stream, instead of filling the memory here. */
        boolean tooMany() {
            return tooMany;
        }

        @Override
        public void changed(ServerNow now) {
            add(() -> event("server", ServerView.of(now, addresses)));
        }

        @Override
        public void gone(ServerId server) {
            add(() -> event("gone", new Gone(server.value())));
        }

        void happened(Activity activity) {
            add(() -> event("activity", ActivityView.of(activity)));
        }

        void changed(JobNow now) {
            add(() -> event("job", JobView.of(now)));
        }

        @Override
        public void console(List<LogLine> lines) {
            add(() -> event("console", lines.stream().map(Line::of).toArray(Line[]::new)));
        }

        @Override
        public void line(LogLine line) {
            add(() -> event("line", Line.of(line)));
        }

        private void add(Supplier<OutboundSseEvent> event) {
            tooMany |= !events.offer(event);
        }

        private OutboundSseEvent event(String name, Object data) {
            return sse.newEventBuilder().name(name).mediaType(MediaType.APPLICATION_JSON_TYPE).data(data).build();
        }
    }

    record Gone(UUID id) {
    }

    @Schema(name = "ConsoleLine", requiredProperties = {"at", "kind", "text"})
    record Line(Instant at, LogLine.Kind kind, String text) {

        private static Line of(LogLine line) {
            return new Line(line.at(), line.kind(), line.text());
        }
    }
}
