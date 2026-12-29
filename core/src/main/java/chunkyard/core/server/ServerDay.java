package chunkyard.core.server;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * What a server has been through in the last 24 hours, as far as Chunkyard knows. How busy it was is only known for the
 * time that Chunkyard was there as well, and who played since the server was started at least.
 *
 * @param crowds one for every time that somebody came or went, and the last one before that day
 * @param loads  one for every minute it was online
 */
public record ServerDay(List<Crowd> crowds, List<Load> loads) {

    static final Duration LENGTH = Duration.ofDays(1);

    public ServerDay {
        crowds = List.copyOf(crowds);
        loads = List.copyOf(loads);
    }

    /** @param players how many were there from then on */
    public record Crowd(Instant at, int players) {
    }

    /**
     * @param processor as in {@link Health}, like the other one
     * @param memory    in megabytes
     */
    public record Load(Instant at, int processor, int memory) {
    }
}
