package chunkyard.core.server;

import java.time.Instant;
import java.util.Collection;

import chunkyard.core.ErrorCode;

/** Learns what happens on the servers, besides what a {@link ServerWatcher} hears. The calls may take a moment. */
public interface ServerEvents {

    /** These people joined or left. Must not ask the server anything, because its answer would wait behind this. */
    default void seen(Server server, Collection<String> names, Instant at) {
    }

    /** Only heard once, although a log can be read a second time. */
    default void joined(Server server, String name, Instant at) {
    }

    default void left(Server server, String name, Instant at) {
    }

    /** It ended on its own or did not get as far as being online. Chunkyard may already be starting it again. */
    default void failed(Server server, ErrorCode problem, Instant at) {
    }

    /** People can join from now on, or Chunkyard is back and the server was online all along. */
    default void online(Server server) {
    }
}
