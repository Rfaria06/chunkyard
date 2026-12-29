package chunkyard.core.server;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import chunkyard.core.server.Health.Trouble;
import chunkyard.core.server.port.ServerRuntime.Usage;

/** Turns what one run of a server uses, and how far time has come in its game, into its {@link Health}. */
final class HealthMeter {

    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int MOMENTS_A_SECOND = 20;
    private static final int MEGABYTE = 1024 * 1024;

    /** Everything that happens in the world happens in here, one thing after the other. */
    private static final Pattern GAME = Pattern.compile("Server thread");
    /** Where Java makes room in its memory, in the words of every version that a server runs on. */
    private static final Pattern CLEANING = Pattern.compile("(?:GC |G1 |VM Thread).*");

    /** All of these are in percent. From here on it is worth asking whether the server still keeps up. */
    private static final int BUSY = 75;
    /** The rest goes into breaks that the game cannot choose. */
    private static final int AT_ITS_LIMIT = 80;
    /** Making room takes as much as one core can do. Servers with enough memory stay far below, however much they do. */
    private static final int MUCH_CLEANING = 100;
    private static final int MOSTLY_CLEANING = 50;
    /** Java's own memory is planned to stay below this, see {@link JavaChoice}. */
    private static final int FULL = 97;
    /** Hardly anybody notices a server that is only a little slower, and one that has recovered has more than that. */
    private static final int SLOW = 90;
    private static final int FAST_AGAIN = 95;

    private final int cores;
    /** Oldest first, like the next one, and not much older than the window. */
    private final Deque<Usage> usages = new ArrayDeque<>();
    private final Deque<GameTime> times = new ArrayDeque<>();
    private boolean slow;
    /** What it was slowed down by the last time. The reason can already be gone while it still catches up. */
    private Optional<Trouble> trouble = Optional.empty();

    HealthMeter(int cores) {
        this.cores = cores;
    }

    void used(Usage usage) {
        usages.addLast(usage);
        while (usages.size() > 2 && usage.clock().minus(second(usages).clock()).compareTo(WINDOW) >= 0) {
            usages.removeFirst();
        }
    }

    /** @param moment how many moments have gone by in the game since its world was made */
    void isAt(Instant now, long moment) {
        times.addLast(new GameTime(now, moment));
        while (times.size() > 2 && Duration.between(second(times).at(), now).compareTo(WINDOW) >= 0) {
            times.removeFirst();
        }
        slow = speed() < (slow ? FAST_AGAIN : SLOW);
    }

    /** Nobody has asked for the time in a while, or it stood still because nobody was there. */
    void forgetTime() {
        times.clear();
        slow = false;
    }

    /** Whether it could be too busy to keep up right now. */
    boolean isBusy() {
        return usages.size() > 1 && latest().game() >= BUSY;
    }

    boolean isSlow() {
        return slow;
    }

    /** Empty until there is something to compare with. */
    Optional<Health> health() {
        if (usages.size() < 2) {
            return Optional.empty();
        }
        trouble = slow ? Optional.of(latest().trouble().or(() -> trouble).orElse(Trouble.COMPUTER)) : Optional.empty();
        Stretch minute = new Stretch(usages.getFirst(), usages.getLast());
        Usage now = usages.getLast();
        return Optional.of(new Health(minute.game(), minute.ofComputer(cores), (int) (now.memory() / MEGABYTE),
                (int) (now.mostMemory() / MEGABYTE),
                now.memory() * 100 >= now.mostMemory() * FULL || minute.isCleaningALot(), speed(), trouble));
    }

    private Stretch latest() {
        return new Stretch(usages.stream().skip(usages.size() - 2L).findFirst().orElseThrow(), usages.getLast());
    }

    /** In percent of what it should be, and full as long as there was no reason to ask. */
    private int speed() {
        if (times.size() < 2) {
            return 100;
        }
        Duration real = Duration.between(times.getFirst().at(), times.getLast().at());
        long moments = times.getLast().moment() - times.getFirst().moment();
        return Math.clamp(percent(Duration.ofSeconds(moments).dividedBy(MOMENTS_A_SECOND), real), 0, 100);
    }

    private static int percent(Duration part, Duration whole) {
        return whole.isPositive() ? (int) Math.round(100.0 * part.toMillis() / whole.toMillis()) : 0;
    }

    private static <T> T second(Deque<T> all) {
        return all.stream().skip(1).findFirst().orElseThrow();
    }

    private record GameTime(Instant at, long moment) {
    }

    /** What was used from one time to another. */
    private record Stretch(Usage from, Usage to) {

        /** What keeps it from being faster. Empty if it is nothing that it uses up itself. */
        Optional<Trouble> trouble() {
            // The game waits while Java makes room, so whoever is short of memory has little to do otherwise.
            if (isCleaningALot() || percent(cleaning(), processor()) >= MOSTLY_CLEANING) {
                return Optional.of(Trouble.MEMORY);
            }
            return game() >= AT_ITS_LIMIT ? Optional.of(Trouble.PROCESSOR) : Optional.empty();
        }

        /** Some servers have a second thread with the same name, which does next to nothing. */
        int game() {
            return Math.min(100, percent(busy(GAME).max(Duration::compareTo).orElse(Duration.ZERO), elapsed()));
        }

        int ofComputer(int cores) {
            return Math.min(100, percent(processor(), elapsed().multipliedBy(cores)));
        }

        boolean isCleaningALot() {
            return percent(cleaning(), elapsed()) >= MUCH_CLEANING;
        }

        private Duration cleaning() {
            return busy(CLEANING).reduce(Duration.ZERO, Duration::plus);
        }

        /** How long each of these threads was busy. */
        private Stream<Duration> busy(Pattern names) {
            return to.threads().stream()
                    .filter(thread -> names.matcher(thread.name()).matches())
                    .map(thread -> from.threads().stream()
                            .filter(before -> before.id() == thread.id())
                            .map(before -> thread.processor().minus(before.processor()))
                            .findFirst().orElse(thread.processor()));
        }

        private Duration processor() {
            return to.processor().minus(from.processor());
        }

        private Duration elapsed() {
            return to.clock().minus(from.clock());
        }
    }
}
