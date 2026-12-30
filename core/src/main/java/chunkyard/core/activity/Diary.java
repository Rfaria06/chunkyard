package chunkyard.core.activity;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;

import chunkyard.core.account.Actor;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.port.Activities;
import chunkyard.core.server.Server;

/**
 * Writes down what happens. Nothing that somebody does ever fails because it could not be written down. It checks no
 * permissions, so it is only for the use cases.
 */
public final class Diary {

    private static final Logger LOG = System.getLogger(Diary.class.getName());
    private static final Duration REMEMBERED = Duration.ofDays(365);

    private final Activities activities;
    private final InstantSource clock;
    private final Set<Consumer<Activity>> watchers = new CopyOnWriteArraySet<>();

    public Diary(Activities activities, InstantSource clock) {
        this.activities = activities;
        this.clock = clock;
    }

    public void note(Actor actor, Server server, What what) {
        note(actor, server, what, "");
    }

    public void note(Actor actor, Server server, What what, String about) {
        note(actor, server, what, about, "", "");
    }

    public void note(Actor actor, Server server, What what, String about, String before, String after) {
        write(clock.instant(), what, Optional.of(actor.name()), Optional.of(server), about, before, after, Optional.empty());
    }

    /** @param target what somebody has to name to take it back */
    public void note(Actor actor, Server server, What what, String about, UUID target) {
        write(clock.instant(), what, Optional.of(actor.name()), Optional.of(server), about, "", "", Optional.of(target));
    }

    /** For what is about Chunkyard itself. */
    public void note(Actor actor, What what, String about, String before, String after) {
        write(clock.instant(), what, Optional.of(actor.name()), Optional.empty(), about, before, after, Optional.empty());
    }

    /**
     * For what happens without a person who has just asked for it.
     *
     * @param by     the name of somebody who did it in the game, or who asked for it a while ago
     * @param server empty if it is about all of them
     */
    public void note(Instant at, Optional<String> by, Optional<Server> server, What what, String about, String before,
            String after) {
        write(at, what, by, server, about, before, after, Optional.empty());
    }

    private void write(Instant at, What what, Optional<String> by, Optional<Server> server, String about, String before,
            String after, Optional<UUID> target) {
        Activity activity = new Activity(UUID.randomUUID(), at, what, by, server.map(Server::id), server.map(Server::name),
                about, before, after, target);
        try {
            activities.add(activity);
            watchers.forEach(watcher -> watcher.accept(activity));
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not write down that something happened: " + what, e);
        }
    }

    /** @return ends the watching */
    Runnable watch(Consumer<Activity> watcher) {
        watchers.add(watcher);
        return () -> watchers.remove(watcher);
    }

    void forgetOld() {
        activities.forgetBefore(clock.instant().minus(REMEMBERED));
    }
}
