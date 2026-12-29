package chunkyard.core.mod.port;

import java.util.Optional;

import chunkyard.core.mod.Source;

/** The keys that people have for some of the places where mods come from. Nobody can read them in what is stored. */
public interface SourceKeys {

    Optional<String> find(Source source);

    void save(Source source, String key);

    void delete(Source source);
}
