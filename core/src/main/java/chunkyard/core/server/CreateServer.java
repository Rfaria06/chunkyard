package chunkyard.core.server;

import java.time.InstantSource;
import java.util.List;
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

    static final Pattern NAME = Pattern.compile("[^\\p{Cntrl}]{1,40}");
    private static final String OLDEST_VERSION = "1.12.2";

    private final ServerFleet fleet;
    private final ServerRuntime runtime;
    private final MinecraftReleases releases;
    private final InstantSource clock;

    public CreateServer(ServerFleet fleet, ServerRuntime runtime, MinecraftReleases releases, InstantSource clock) {
        this.fleet = fleet;
        this.runtime = runtime;
        this.releases = releases;
        this.clock = clock;
    }

    public NewServerOptions options(Actor actor) {
        actor.requireAdmin();
        return new NewServerOptions(versions(), MemoryRange.on(runtime.memory()));
    }

    /** Returns at once, while the server is still being prepared and started. */
    public ServerNow create(Actor actor, NewServer wish) {
        actor.requireAdmin();
        String name = wish.name().strip();
        if (!NAME.matcher(name).matches()) {
            throw new ChunkyardException(ErrorCode.SERVER_NAME_INVALID);
        }
        if (!wish.licenceAccepted()) {
            throw new ChunkyardException(ErrorCode.LICENCE_NOT_ACCEPTED);
        }
        NewServerOptions options = options(actor);
        String version = wish.version().orElseGet(() -> options.versions().getFirst());
        if (!options.versions().contains(version)) {
            throw new ChunkyardException(ErrorCode.VERSION_UNKNOWN);
        }
        int memory = wish.memory().orElse(options.memory().usual());
        if (!options.memory().contains(memory)) {
            throw new ChunkyardException(ErrorCode.MEMORY_INVALID);
        }
        int java = JavaChoice.atLeast(releases.program(version).java());
        return fleet.add(port -> new Server(new ServerId(UUID.randomUUID()), name, nextPicture(), version, java, memory,
                port, JoinKey.random(), actor.name(), true, Optional.empty()), actor.id(), clock.instant());
    }

    private List<String> versions() {
        List<String> all = releases.versions();
        int oldest = all.indexOf(OLDEST_VERSION);
        return oldest < 0 ? all : all.subList(0, oldest + 1);
    }

    private Picture nextPicture() {
        Picture[] pictures = Picture.values();
        return pictures[fleet.all().size() % pictures.length];
    }
}
