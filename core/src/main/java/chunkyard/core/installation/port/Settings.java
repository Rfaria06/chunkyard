package chunkyard.core.installation.port;

import java.util.Optional;

/** What people changed about Chunkyard itself. Everything they never touched has its default where it is used. */
public interface Settings {

    Optional<String> get(String name);

    void set(String name, String value);
}
