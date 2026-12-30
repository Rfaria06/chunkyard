package chunkyard.core.activity;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

import chunkyard.core.activity.Activity.Topic;
import chunkyard.core.server.ServerId;

/**
 * What somebody wants to know about. Everything that is empty does not matter.
 *
 * @param by        the name of a person or player
 * @param unasked   whether it is only about what Chunkyard did on its own
 * @param servers   only what happened on one of these
 * @param before    only what happened earlier
 */
public record ActivityFilter(Optional<String> by, boolean unasked, Optional<Set<ServerId>> servers, Optional<Topic> topic,
        Optional<Instant> before) {
}
