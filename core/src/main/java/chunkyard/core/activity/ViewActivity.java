package chunkyard.core.activity;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import chunkyard.core.UseCase;
import chunkyard.core.account.AccessBook;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.port.Activities;
import chunkyard.core.server.ServerId;

/** Who did what. Helpers get to know what happens on their servers. */
@UseCase
public final class ViewActivity {

    private static final int MOST = 50;

    private final Activities activities;
    private final Diary diary;
    private final AccessBook access;

    public ViewActivity(Activities activities, Diary diary, AccessBook access) {
        this.activities = activities;
        this.diary = diary;
        this.access = access;
    }

    /** Up to 50, newest first. */
    public List<Activity> find(Actor actor, ActivityFilter wish) {
        return activities.find(new ActivityFilter(wish.by(), wish.unasked(), visible(actor, wish.servers()), wish.topic(),
                wish.before()), MOST);
    }

    /** The names of everybody who did something. */
    public List<String> people(Actor actor) {
        return activities.people(visible(actor, Optional.empty()));
    }

    private static Optional<Set<ServerId>> visible(Actor actor, Optional<Set<ServerId>> wanted) {
        if (actor.admin()) {
            return wanted;
        }
        return Optional.of(Set.copyOf(wanted.orElse(actor.helps()).stream().filter(actor.helps()::contains).toList()));
    }

    /**
     * Tells the watcher about everything that happens from now on.
     *
     * @return ends the watching
     */
    public Runnable watch(Actor actor, Consumer<Activity> watcher) {
        return diary.watch(activity -> {
            if (actor.admin() || activity.server().filter(access.of(actor.id())::contains).isPresent()) {
                watcher.accept(activity);
            }
        });
    }
}
