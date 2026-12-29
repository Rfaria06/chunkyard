package chunkyard.core.server;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * What a person asks for. Everything they leave out is chosen for them.
 *
 * @param start whether to start it right away. A world is made with the mods that are there at that moment, so somebody
 *              who wants some should choose them first
 */
public record NewServer(String name, ServerKind kind, Optional<String> version, OptionalInt memory, boolean start,
        boolean licenceAccepted) {
}
