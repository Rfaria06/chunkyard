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

    private static final Pattern NAME = Pattern.compile("[^\\p{Cntrl}]{1,40}");
    private static final String OLDEST_VERSION = "1.12.2";

    private static final int MIN_MEMORY = 2048;
    private static final int PLENTY_OF_MEMORY = 4096;
    private static final int MEMORY_STEP = 1024;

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
        int all = runtime.memory();
        // The computer needs some for itself.
        int max = Math.max(MIN_MEMORY, wholeSteps(all - MEMORY_STEP));
        // Rounded, because a computer with 16 GB reports a little less.
        int suggested = Math.clamp(wholeSteps(all / 4 + MEMORY_STEP / 2), MIN_MEMORY, PLENTY_OF_MEMORY);
        return new NewServerOptions(versions(), suggested, MIN_MEMORY, max);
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
        int memory = wish.memory().orElse(options.suggestedMemory());
        if (memory < options.minMemory() || memory > options.maxMemory()) {
            throw new ChunkyardException(ErrorCode.MEMORY_INVALID);
        }
        int java = JavaChoice.atLeast(releases.program(version).java());
        return fleet.add(port -> new Server(new ServerId(UUID.randomUUID()), name, nextWorld(), version, java, memory,
                port, JoinKey.random(), actor.name(), true, Optional.empty()), actor.id(), clock.instant());
    }

    private List<String> versions() {
        List<String> all = releases.versions();
        int oldest = all.indexOf(OLDEST_VERSION);
        return oldest < 0 ? all : all.subList(0, oldest + 1);
    }

    private World nextWorld() {
        World[] worlds = World.values();
        return worlds[fleet.all().size() % worlds.length];
    }

    private static int wholeSteps(int memory) {
        return memory / MEMORY_STEP * MEMORY_STEP;
    }
}
