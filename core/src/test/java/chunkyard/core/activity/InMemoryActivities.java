package chunkyard.core.activity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.port.Activities;
import chunkyard.core.server.ServerId;

public final class InMemoryActivities implements Activities {

    private final List<Activity> all = new ArrayList<>();

    @Override
    public synchronized void add(Activity activity) {
        all.add(activity);
    }

    @Override
    public synchronized List<Activity> find(ActivityFilter filter, int most) {
        return all.reversed().stream()
                .filter(one -> filter.by().isEmpty() || one.by().equals(filter.by()))
                .filter(one -> !filter.unasked() || one.by().isEmpty())
                .filter(one -> filter.servers().isEmpty() || one.server().filter(filter.servers().get()::contains).isPresent())
                .filter(one -> filter.topic().isEmpty() || one.what().topic() == filter.topic().get())
                .filter(one -> filter.before().isEmpty() || one.at().isBefore(filter.before().get()))
                .limit(most)
                .toList();
    }

    @Override
    public synchronized List<String> people(Optional<Set<ServerId>> servers) {
        return all.stream()
                .filter(one -> servers.isEmpty() || one.server().filter(servers.get()::contains).isPresent())
                .flatMap(one -> one.by().stream()).distinct().sorted().toList();
    }

    @Override
    public synchronized void forgetBefore(Instant time) {
        all.removeIf(one -> one.at().isBefore(time));
    }

    /** Oldest first. */
    public synchronized List<What> whats() {
        return all.stream().map(Activity::what).toList();
    }

    public synchronized Activity last(What what) {
        return all.reversed().stream().filter(one -> one.what() == what).findFirst().orElseThrow();
    }
}
