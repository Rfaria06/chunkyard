package chunkyard.core.arrival;

import java.io.InputStream;
import java.time.Duration;
import java.time.InstantSource;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.server.CreateServer;
import chunkyard.core.server.MemoryRange;
import chunkyard.core.server.MinecraftVersion;
import chunkyard.core.server.NewServer;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerFolders.ServerFile;
import chunkyard.core.server.port.ServerFolders.Zip;
import chunkyard.core.server.port.ServerRuntime;

/**
 * Makes a server from a zip, with the folder of another server or only a world in it. First somebody uploads the zip and gets
 * to know what is in there, and then they make a server from it. {@link Unpacking} does the rest when it starts.
 */
@UseCase
public final class ImportServer {

    /** How long a zip waits for somebody to go on. */
    private static final Duration PATIENCE = Duration.ofDays(1);
    /** Left for the worlds that are played at the same time. */
    private static final long KEEP_FREE = 1L << 30;
    private static final int LONGEST_NAME = 40;

    private final ServerFleet fleet;
    private final CreateServer createServer;
    private final ServerRuntime runtime;
    private final ServerFolders folders;
    private final InstantSource clock;

    public ImportServer(ServerFleet fleet, CreateServer createServer, ServerRuntime runtime, ServerFolders folders,
            InstantSource clock) {
        this.fleet = fleet;
        this.createServer = createServer;
        this.runtime = runtime;
        this.folders = folders;
        this.clock = clock;
    }

    /**
     * Keeps the zip and says what is in it.
     *
     * @param file the name of the zip, which is often what people call the server
     * @throws ChunkyardException with {@code IMPORT_EMPTY} if there is neither a server nor a world in it
     */
    public FoundServer look(Actor actor, String file, InputStream zip) {
        actor.requireAdmin();
        clearAway();
        ServerId id = new ServerId(UUID.randomUUID());
        try {
            folders.save(id, Unpacking.ZIP, zip);
            return describe(actor, id, file);
        } catch (RuntimeException e) {
            folders.deleteAll(id);
            throw e;
        }
    }

    private FoundServer describe(Actor actor, ServerId id, String file) {
        Arrival arrival;
        try (Zip zip = folders.openZip(id, Unpacking.ZIP)) {
            arrival = new Arrival(zip);
        }
        if (folders.freeSpace() - arrival.size() < KEEP_FREE) {
            throw new ChunkyardException(ErrorCode.DISK_FULL);
        }
        Map<ServerKind, List<String>> versions = new EnumMap<>(ServerKind.class);
        for (ServerKind kind : ServerKind.values()) {
            versions.put(kind, versions(actor, kind, arrival.version()));
        }
        MemoryRange memory = MemoryRange.beside(fleet.all(), runtime.memory());
        int usual = memory.suiting(arrival.kind().changesTheGameOfFriends() ? arrival.mods() : 0);
        return new FoundServer(id, name(arrival, file), arrival.onlyWorld(), arrival.kind(), arrival.version(), versions,
                arrival.worlds(), arrival.mods(), arrival.size(), memory, usual);
    }

    /** No version can open a world that a newer one has played. */
    private List<String> versions(Actor actor, ServerKind kind, Optional<String> played) {
        try {
            return played.filter(MinecraftVersion::isFinished).isPresent()
                    ? createServer.versionsFor(actor, kind, played.get())
                    : createServer.versions(actor, kind);
        } catch (ChunkyardException e) {
            if (kind == ServerKind.VANILLA) {
                throw e;
            }
            return List.of();
        }
    }

    private static String name(Arrival arrival, String file) {
        String fileName = file.replaceFirst("(?i)\\.zip$", "").replace('_', ' ');
        return Stream.of(arrival.name(), Optional.of(fileName)).flatMap(Optional::stream)
                .map(name -> name.replaceAll("\\p{Cntrl}+", " ").strip())
                .filter(name -> !name.isEmpty())
                .map(name -> name.substring(0, Math.min(name.length(), LONGEST_NAME)).strip())
                .findFirst().orElse("");
    }

    /**
     * Makes a server from what {@link #look} has found. It starts right away, unless somebody wants to choose its mods first.
     *
     * @param wish has to name a version
     */
    public ServerNow create(Actor actor, ServerId id, NewServer wish) {
        actor.requireAdmin();
        if (fleet.has(id) || !folders.contains(id, Unpacking.ZIP)) {
            throw new ChunkyardException(ErrorCode.IMPORT_NOT_FOUND);
        }
        return createServer.createFromFiles(actor, id, wish);
    }

    /** Somebody has changed their mind. */
    public void discard(Actor actor, ServerId id) {
        actor.requireAdmin();
        if (!fleet.has(id) && isOnlyZip(id)) {
            folders.deleteAll(id);
        }
    }

    /** What nobody has made a server from. Any other folder that Chunkyard does not know stays, as it may be all that is left. */
    private void clearAway() {
        folders.all().stream()
                .filter(id -> !fleet.has(id) && isOnlyZip(id))
                .filter(id -> folders.files(id).getFirst().modified().plus(PATIENCE).isBefore(clock.instant()))
                .forEach(folders::deleteAll);
    }

    private boolean isOnlyZip(ServerId id) {
        List<ServerFile> files = folders.files(id);
        return files.size() == 1 && files.getFirst().path().startsWith(Unpacking.ZIP);
    }
}
