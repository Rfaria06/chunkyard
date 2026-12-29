package chunkyard.core.server;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.InstantSource;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.server.port.MinecraftReleases;
import chunkyard.core.server.port.ServerRuntime;

@UseCase
public final class CreateServer {

    private static final Logger LOG = System.getLogger(CreateServer.class.getName());

    static final Pattern NAME = Pattern.compile("[^\\p{Cntrl}]{1,40}");
    private static final String OLDEST_VERSION = "1.12.2";

    private final ServerFleet fleet;
    private final ServerRuntime runtime;
    private final MinecraftReleases releases;
    private final ServerPrograms programs;
    private final InstantSource clock;

    public CreateServer(ServerFleet fleet, ServerRuntime runtime, MinecraftReleases releases, ServerPrograms programs,
            InstantSource clock) {
        this.fleet = fleet;
        this.runtime = runtime;
        this.releases = releases;
        this.programs = programs;
        this.clock = clock;
    }

    public NewServerOptions options(Actor actor) {
        actor.requireAdmin();
        Map<ServerKind, List<String>> versions = new EnumMap<>(ServerKind.class);
        for (ServerKind kind : ServerKind.values()) {
            try {
                versions.put(kind, versions(kind));
            } catch (ChunkyardException e) {
                if (kind == ServerKind.VANILLA) {
                    throw e;
                }
                // The normal game does not have to wait for the others.
                LOG.log(Level.WARNING, "Nobody can create a server of the kind " + kind + " right now", e);
                versions.put(kind, List.of());
            }
        }
        return new NewServerOptions(versions, MemoryRange.on(runtime.memory()));
    }

    /** Returns at once, also if the server is still being prepared and started. */
    public ServerNow create(Actor actor, NewServer wish) {
        actor.requireAdmin();
        String name = wish.name().strip();
        if (!NAME.matcher(name).matches()) {
            throw new ChunkyardException(ErrorCode.SERVER_NAME_INVALID);
        }
        if (!wish.licenceAccepted()) {
            throw new ChunkyardException(ErrorCode.LICENCE_NOT_ACCEPTED);
        }
        List<String> versions = versions(wish.kind());
        String version = wish.version().or(() -> versions.stream().findFirst())
                .orElseThrow(() -> new ChunkyardException(ErrorCode.VERSION_UNKNOWN));
        if (!versions.contains(version)) {
            throw new ChunkyardException(ErrorCode.VERSION_UNKNOWN);
        }
        MemoryRange possible = MemoryRange.on(runtime.memory());
        int memory = wish.memory().orElse(possible.usual());
        if (!possible.contains(memory)) {
            throw new ChunkyardException(ErrorCode.MEMORY_INVALID);
        }
        int java = JavaChoice.atLeast(releases.program(version).java());
        return fleet.add(port -> new Server(new ServerId(UUID.randomUUID()), name, nextPicture(), wish.kind(), version,
                java, memory, port, JoinKey.random(), actor.name(), wish.start(), Optional.empty()), actor.id(),
                clock.instant());
    }

    private List<String> versions(ServerKind kind) {
        MinecraftVersion oldest = new MinecraftVersion(OLDEST_VERSION);
        return programs.versions(kind).stream()
                .filter(version -> MinecraftVersion.isFinished(version)
                        && new MinecraftVersion(version).compareTo(oldest) >= 0)
                .toList();
    }

    private Picture nextPicture() {
        Picture[] pictures = Picture.values();
        return pictures[fleet.all().size() % pictures.length];
    }
}
