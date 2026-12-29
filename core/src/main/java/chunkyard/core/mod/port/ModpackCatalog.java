package chunkyard.core.mod.port;

import java.io.InputStream;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import chunkyard.core.mod.ModpackContent;
import chunkyard.core.mod.ModpackOffer;
import chunkyard.core.mod.ModpackRelease;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.Topic;

/**
 * Where modpacks come from, one for each source. Every method can throw {@code MODS_UNREACHABLE}, and
 * {@code SOURCE_NOT_CONNECTED} or {@code SOURCE_KEY_WRONG} if it only answers with a key.
 */
public interface ModpackCatalog {

    Source source();

    /**
     * The best first, and only what can run on a server.
     *
     * @param minecraft the versions of the game that a server can have
     * @param words     what somebody is looking for. Without any, it is what most people use
     * @param skip      how many were seen already
     */
    List<ModpackOffer> search(Topic topic, Collection<String> minecraft, String words, int skip);

    /** Every version of a modpack that a server can have, newest first. Empty if there is no such modpack. */
    List<ModpackRelease> releases(String project);

    /** Finds out what a version is made of, without downloading all of it. */
    ModpackContent look(ModpackRelease release);

    /** What its makers say is new in a version. */
    String news(ModpackRelease release);

    /** A picture in a format that every browser shows. */
    Optional<byte[]> picture(String project);

    /** Everything about a version in one zip, except for what has to be downloaded one by one. */
    InputStream download(ModpackRelease release);

    InputStream download(ModpackContent.Item item);
}
