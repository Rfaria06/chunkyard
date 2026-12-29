package chunkyard.core.server;

import java.util.Optional;
import java.util.OptionalInt;

/** What a person asks for. Everything they leave out is chosen for them. */
public record NewServer(String name, Optional<String> version, OptionalInt memory, boolean licenceAccepted) {
}
