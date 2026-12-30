package chunkyard.core.activity.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import chunkyard.core.activity.Activity;
import chunkyard.core.activity.ActivityFilter;
import chunkyard.core.server.ServerId;

public interface Activities {

    void add(Activity activity);

    /** Newest first. */
    List<Activity> find(ActivityFilter filter, int most);

    /**
     * The names of everybody who did something, in the order of the alphabet.
     *
     * @param servers empty if it does not matter where
     */
    List<String> people(Optional<Set<ServerId>> servers);

    void forgetBefore(Instant time);
}
