package chunkyard.core.server;

import java.time.Instant;
import java.util.Collection;

/** Learns what happens on the servers, besides what a {@link ServerWatcher} hears. The calls may take a moment. */
public interface ServerEvents {

    /** These people joined or left. Must not ask the server anything, because its answer would wait behind this. */
    default void seen(Server server, Collection<String> names, Instant at) {
    }

    /** People can join from now on, or Chunkyard is back and the server was online all along. */
    default void online(Server server) {
    }
}
