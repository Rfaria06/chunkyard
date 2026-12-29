package chunkyard.core.server;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.function.Function;

import chunkyard.core.server.ServerDay.Crowd;
import chunkyard.core.server.ServerDay.Load;

/** Writes down what becomes a {@link ServerDay}, and forgets what is older. */
final class DayBook {

    /** A little less than a minute, as nobody looks at a server at exactly the same second. */
    private static final Duration BETWEEN_LOADS = Duration.ofSeconds(50);

    private final Deque<Crowd> crowds = new ArrayDeque<>();
    private final Deque<Load> loads = new ArrayDeque<>();

    void playing(Instant at, int players) {
        if (crowds.isEmpty() ? players > 0 : crowds.getLast().players() != players) {
            crowds.addLast(new Crowd(at, players));
            // The first one says how many were there when the day began, so it may be older.
            forget(crowds, 1, Crowd::at, at);
        }
    }

    void measured(Instant at, Health health) {
        if (loads.isEmpty() || !loads.getLast().at().plus(BETWEEN_LOADS).isAfter(at)) {
            loads.addLast(new Load(at, health.processor(), health.memory()));
            forget(loads, 0, Load::at, at);
        }
    }

    ServerDay until(Instant now) {
        forget(crowds, 1, Crowd::at, now);
        forget(loads, 0, Load::at, now);
        return new ServerDay(List.copyOf(crowds), List.copyOf(loads));
    }

    /** @param older how many from before that day may stay */
    private static <T> void forget(Deque<T> all, int older, Function<T, Instant> at, Instant now) {
        Instant begin = now.minus(ServerDay.LENGTH);
        while (all.size() > older && at.apply(all.stream().skip(older).findFirst().orElseThrow()).isBefore(begin)) {
            all.removeFirst();
        }
    }
}
