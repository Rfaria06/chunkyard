package chunkyard.core.server;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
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
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.server.port.ServerRuntime;

@UseCase
public final class CreateServer {

    private static final Logger LOG = System.getLogger(CreateServer.class.getName());

    static final Pattern NAME = Pattern.compile("[^\\p{Cntrl}]{1,40}");
    private static final String OLDEST_VERSION = "1.12.2";

    private final ServerFleet fleet;
    private final ServerRuntime runtime;
    private final ServerPrograms programs;
    private final Diary diary;
    private final InstantSource clock;

    public CreateServer(ServerFleet fleet, ServerRuntime runtime, ServerPrograms programs, Diary diary,
            InstantSource clock) {
        this.fleet = fleet;
        this.runtime = runtime;
        this.programs = programs;
        this.diary = diary;
        this.clock = clock;
    }

    public NewServerOptions options(Actor actor) {
        actor.requireAdmin();
        Map<ServerKind, List<String>> versions = new EnumMap<>(ServerKind.class);
        Map<ServerKind, List<String>> unfinished = new EnumMap<>(ServerKind.class);
        for (ServerKind kind : ServerKind.values()) {
            unfinished.put(kind, List.of());
            try {
                versions.put(kind, versions(kind));
                unfinished.put(kind, unfinished(kind));
            } catch (ChunkyardException e) {
                if (kind == ServerKind.VANILLA) {
                    throw e;
                }
                // The normal game does not have to wait for the others.
                LOG.log(Level.WARNING, "Nobody can create a server of the kind " + kind + " right now", e);
                versions.put(kind, List.of());
            }
        }
        return new NewServerOptions(versions, unfinished, MemoryRange.beside(fleet.all(), runtime.memory()));
    }

    /** Returns at once, also if the server is still being prepared and started. */
    public ServerNow create(Actor actor, NewServer wish) {
        actor.requireAdmin();
        return create(actor, newId(), wish, versions(wish.kind()), What.SERVER_CREATED);
    }

    /**
     * For files that somebody has brought from another server.
     *
     * @param id whose folder has them already
     */
    public ServerNow createFromFiles(Actor actor, ServerId id, NewServer wish) {
        actor.requireAdmin();
        return create(actor, id, wish, versions(wish.kind()), What.SERVER_IMPORTED);
    }

    /** For a modpack, which knows itself which software it needs. That can also be one that is not finished. */
    public ServerNow createForModpack(Actor actor, NewServer wish) {
        actor.requireAdmin();
        return create(actor, newId(), wish, versions(ServerKind.VANILLA), What.SERVER_CREATED);
    }

    /** The versions of Minecraft that a server can have, whatever loads its mods. */
    public List<String> versions(Actor actor) {
        return versions(actor, ServerKind.VANILLA);
    }

    /** The versions that a certain kind of server can have, newest first. */
    public List<String> versions(Actor actor, ServerKind kind) {
        actor.requireAdmin();
        return versions(kind);
    }

    private static ServerId newId() {
        return new ServerId(UUID.randomUUID());
    }

    private ServerNow create(Actor actor, ServerId id, NewServer wish, List<String> versions, What what) {
        String name = wish.name().strip();
        if (!NAME.matcher(name).matches()) {
            throw new ChunkyardException(ErrorCode.SERVER_NAME_INVALID);
        }
        if (!wish.licenceAccepted()) {
            throw new ChunkyardException(ErrorCode.LICENCE_NOT_ACCEPTED);
        }
        String version = wish.version().or(() -> versions.stream().findFirst())
                .orElseThrow(() -> new ChunkyardException(ErrorCode.VERSION_UNKNOWN));
        boolean daring = !versions.contains(version);
        if (daring && !unfinished(wish.kind()).contains(version)) {
            throw new ChunkyardException(ErrorCode.VERSION_UNKNOWN);
        }
        int java = programs.java(version);
        MemoryRange possible = MemoryRange.beside(fleet.all(), runtime.memory());
        int memory = wish.memory().orElse(possible.usual());
        if (!possible.contains(memory)) {
            throw new ChunkyardException(ErrorCode.MEMORY_INVALID);
        }
        ServerNow created = fleet.add(port -> new Server(id, name, nextPicture(), wish.kind(), version,
                java, memory, port, JoinKey.random(), actor.name(), wish.start(), daring, Optional.empty(), Duration.ZERO),
                actor.id(), clock.instant());
        diary.note(actor, created.server(), what, version);
        return created;
    }

    /**
     * The versions that can open a world, newest first.
     *
     * @param played the version that has played it. Those that are not finished only count if there is no other that can
     */
    public List<String> versionsFor(Actor actor, ServerKind kind, String played) {
        actor.requireAdmin();
        List<String> finished = versions(kind).stream()
                .filter(version -> new MinecraftVersion(version).isAtLeast(played)).toList();
        return finished.isEmpty()
                ? unfinished(kind).stream().filter(version -> new MinecraftVersion(version).isAtLeast(played)).toList()
                : finished;
    }

    private List<String> unfinished(ServerKind kind) {
        return programs.unfinished(kind).stream().filter(CreateServer::isYoungEnough).toList();
    }

    private static boolean isYoungEnough(String version) {
        return new MinecraftVersion(version).isAtLeast(OLDEST_VERSION);
    }

    private List<String> versions(ServerKind kind) {
        return programs.versions(kind).stream()
                .filter(version -> MinecraftVersion.isFinished(version) && isYoungEnough(version))
                .toList();
    }

    private Picture nextPicture() {
        Picture[] pictures = Picture.values();
        return pictures[fleet.all().size() % pictures.length];
    }
}
