package chunkyard.core.setting;

import java.util.Map;
import java.util.Optional;

/** Where a server keeps a setting, which differs between the versions of Minecraft. */
sealed interface Place {

    /** The values that Minecraft writes differently, by what Chunkyard calls them. */
    default Map<String, String> words() {
        return Map.of();
    }

    default String toMinecraft(String value) {
        return words().getOrDefault(value, value);
    }

    /**
     * In server.properties.
     *
     * @param control what it is called in {@link chunkyard.core.server.port.ServerControl}
     * @param command changes it on a running server without that
     */
    record Property(String name, Optional<String> control, Optional<Command> command, Map<String, String> words)
            implements Place {
    }

    /**
     * The value stands at the end.
     *
     * @param written whether the server also writes it into server.properties then
     */
    record Command(String text, Map<String, String> words, boolean written) {

        String with(String value) {
            return text + " " + words.getOrDefault(value, value);
        }
    }

    /** A game rule, which belongs to the world. */
    record Rule(String name, Map<String, String> words) implements Place {
    }

    /** Chunkyard keeps it itself. */
    record Own() implements Place {
    }

    /** This version does not have it. */
    record Nowhere() implements Place {
    }
}
