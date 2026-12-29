package chunkyard.core.server;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;

import chunkyard.core.ChunkyardException;
import chunkyard.core.server.port.MinecraftReleases;

/**
 * Which versions of the game friends can join a server with. That is asked for in the background and remembered, because
 * a friend who opens the join page should not have to wait for it.
 */
public final class FriendVersions implements ServerEvents {

    private static final Logger LOG = System.getLogger(FriendVersions.class.getName());

    private final MinecraftReleases releases;
    /** By the version of the server. */
    private final Map<String, List<String>> known = new ConcurrentHashMap<>();

    public FriendVersions(MinecraftReleases releases) {
        this.releases = releases;
    }

    /**
     * Newest first. Only the server's own as long as nobody knows better, and for a server with mods, because friends need
     * the same mods and those rarely work with another version.
     */
    public List<String> of(Server server) {
        List<String> own = List.of(server.version());
        return server.kind().changesTheGameOfFriends() ? own : known.getOrDefault(server.version(), own);
    }

    @Override
    public void online(Server server) {
        look(server.version());
    }

    /** Looks again, because a new release can understand the ones before it. */
    public void look(String version) {
        try {
            known.put(version, find(version));
        } catch (ChunkyardException e) {
            LOG.log(Level.WARNING, "Could not find out which versions can join a server with " + version, e);
        }
    }

    /** Only versions that came right after each other ever understood each other. */
    private List<String> find(String version) {
        List<String> all = releases.versions().stream().filter(MinecraftVersion::isFinished).toList();
        OptionalInt protocol = releases.protocol(version);
        int own = all.indexOf(version);
        if (own < 0 || protocol.isEmpty()) {
            return List.of(version);
        }
        int newest = own;
        while (newest > 0 && releases.protocol(all.get(newest - 1)).equals(protocol)) {
            newest--;
        }
        int oldest = own;
        while (oldest < all.size() - 1 && releases.protocol(all.get(oldest + 1)).equals(protocol)) {
            oldest++;
        }
        return List.copyOf(all.subList(newest, oldest + 1));
    }
}
