package chunkyard.core.mod.port;

import java.io.InputStream;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import chunkyard.core.mod.Offer;
import chunkyard.core.mod.Release;
import chunkyard.core.mod.Source;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerKind;

/**
 * Where mods and plugins come from, one for each source. Every method can throw {@code MODS_UNREACHABLE}, and
 * {@code SOURCE_NOT_CONNECTED} or {@code SOURCE_KEY_WRONG} if it only answers with a key.
 */
public interface ModCatalog {

    Source source();

    /**
     * What fits a server, the best first.
     *
     * @param words what somebody is looking for. Without any, it is what most people use
     * @param skip  how many were seen already
     */
    List<Offer> search(Target target, String words, int skip);

    /** The newest release of a project for this kind of server. Unfinished ones only count if there is nothing else. */
    Optional<Release> newest(Target target, String project);

    /**
     * Finds out what files are, by their SHA-1. What the catalog does not know is missing in the answer.
     *
     * @param kind of the server that has them
     */
    Map<String, Release> recognise(ServerKind kind, Collection<String> sha1s);

    /**
     * The newest release for the target of everything that these are releases of, by project. It is at least as finished,
     * and can be the same one or an older one. What has none is missing in the answer.
     */
    Map<String, Release> fitting(Target target, Collection<Release> releases);

    /** What its makers say is new in a release, in Markdown. */
    String news(String release);

    /** A picture in a format that every browser shows. */
    Optional<byte[]> picture(String project);

    InputStream download(Release.Jar jar);

    /** @param version of Minecraft */
    record Target(ServerKind kind, String version) {

        public static Target of(Server server) {
            return new Target(server.kind(), server.version());
        }
    }
}
