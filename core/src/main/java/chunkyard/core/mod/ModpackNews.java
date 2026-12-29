package chunkyard.core.mod;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

import chunkyard.core.server.MinecraftVersion;
import chunkyard.core.server.PropertyFiles;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerFolders;

/**
 * Knows whether there is something newer than the modpack of a server. That is only kept in memory, because not every
 * source allows more. It checks no permissions, so it is only for the use cases.
 */
public final class ModpackNews {

    private static final String SILENCED = ".chunkyard/modpack-silenced.properties";
    private static final String RELEASE = "release";

    private final ModShelf shelf;
    private final ModpackCatalogs catalogs;
    private final PropertyFiles files;
    private final Map<ServerId, Found> found = new ConcurrentHashMap<>();

    public ModpackNews(ModShelf shelf, ModpackCatalogs catalogs, ServerFolders folders) {
        this.shelf = shelf;
        this.catalogs = catalogs;
        this.files = new PropertyFiles(folders);
    }

    /** @param now the version of the modpack that the server had when somebody looked */
    private record Found(String now, Optional<ModpackRelease> newer) {
    }

    /** Asks the catalog, if the server has a modpack. */
    void look(Server server) {
        shelf.modpack(server.id()).ifPresent(modpack -> found.put(server.id(),
                new Found(modpack.release(), newer(modpack, catalogs.releases(modpack.source(), modpack.project())))));
    }

    /**
     * Only what is at least as finished as the version that the server has. Some modpacks go on for several versions of
     * Minecraft side by side, and then the server first stays with its own. No world can go back to an older Minecraft.
     */
    private static Optional<ModpackRelease> newer(Modpack modpack, List<ModpackRelease> releases) {
        Optional<ModpackRelease> now = releases.stream().filter(one -> one.id().equals(modpack.release())).findFirst();
        return now.flatMap(known -> releases.stream()
                .filter(one -> one.published().isAfter(known.published()))
                .filter(one -> one.maturity().compareTo(known.maturity()) <= 0)
                .filter(one -> new MinecraftVersion(one.minecraft()).isAtLeast(known.minecraft()))
                .min(Comparator.comparing((ModpackRelease one) -> one.kind() != known.kind())
                        .thenComparing(one -> !one.minecraft().equals(known.minecraft()))
                        .thenComparing(ModpackRelease::published, Comparator.reverseOrder())));
    }

    /** Whether anybody has looked since the server got the version that it has now. */
    boolean isKnown(ServerId server) {
        return shelf.modpack(server).filter(modpack -> of(server, modpack).isPresent()).isPresent();
    }

    /** What was found the last time. */
    Optional<ModpackRelease> newer(ServerId server) {
        return shelf.modpack(server).flatMap(modpack -> of(server, modpack)).flatMap(Found::newer);
    }

    private Optional<Found> of(ServerId server, Modpack modpack) {
        return Optional.ofNullable(found.get(server)).filter(known -> known.now().equals(modpack.release()));
    }

    /** Whether people should hear about this version. */
    boolean isWorthTelling(ServerId server, ModpackRelease release) {
        return !release.id().equals(files.read(server, SILENCED).getProperty(RELEASE));
    }

    /** @param release nobody has to hear about it anymore. Empty if they should hear about everything */
    void silence(ServerId server, Optional<ModpackRelease> release) {
        Properties notes = new Properties();
        release.ifPresent(one -> notes.setProperty(RELEASE, one.id()));
        files.write(server, SILENCED, notes);
    }
}
