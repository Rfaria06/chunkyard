package chunkyard.core.world;

import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobNow;
import chunkyard.core.job.JobRunner;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;

/** A server has as many worlds as people like, and changing to another one never touches the one before. */
@UseCase
public final class ManageWorlds {

    private static final Pattern NAME = Pattern.compile("[^\\p{Cntrl}]{1,40}");
    /** Minecraft takes a number or any text. */
    private static final Pattern SEED = Pattern.compile("[^\\p{Cntrl}]{1,100}");

    private final ServerFleet fleet;
    private final WorldShelf shelf;
    private final JobRunner runner;
    private final Diary diary;

    public ManageWorlds(ServerFleet fleet, WorldShelf shelf, JobRunner runner, Diary diary) {
        this.fleet = fleet;
        this.shelf = shelf;
        this.runner = runner;
        this.diary = diary;
    }

    public List<World> list(Actor actor, ServerId server) {
        actor.requireHelper(server);
        return shelf.all(server(server));
    }

    /** The server goes on with the world it has, until somebody chooses the new one. */
    public World create(Actor actor, ServerId id, String name, Optional<String> seed) {
        actor.requireAdmin();
        Server server = server(id);
        Optional<String> chosen = seed.map(String::strip).filter(text -> !text.isEmpty());
        if (chosen.isPresent() && !SEED.matcher(chosen.get()).matches()) {
            throw new ChunkyardException(ErrorCode.WORLD_NAME_INVALID);
        }
        World world = one(server, shelf.create(server, valid(name), chosen));
        diary.note(actor, server, What.WORLD_CREATED, nameOf(world));
        return world;
    }

    /**
     * Adds a world out of a zip, which can hold other things as well.
     *
     * @param name what to call it. Without one, it keeps the name it has
     */
    public World upload(Actor actor, ServerId id, Optional<String> name, InputStream zip) {
        actor.requireAdmin();
        Server server = server(id);
        Optional<String> wish = name.filter(text -> !text.isBlank()).map(ManageWorlds::valid);
        World world = one(server, shelf.upload(server, wish, zip));
        diary.note(actor, server, What.WORLD_UPLOADED, nameOf(world));
        return world;
    }

    public World rename(Actor actor, ServerId id, WorldId world, String name) {
        actor.requireAdmin();
        Server server = server(id);
        String before = nameOf(one(server, world));
        shelf.rename(id, world, valid(name));
        World renamed = one(server, world);
        diary.note(actor, server, What.WORLD_RENAMED, "", before, nameOf(renamed));
        return renamed;
    }

    /** A server that is online restarts for it, and whoever is playing gets a countdown first. */
    public List<World> use(Actor actor, ServerId id, WorldId world) {
        actor.requireAdmin();
        Server server = server(id);
        World wanted = one(server, world);
        if (!wanted.inUse()) {
            boolean online = fleet.awaitOnline(id);
            shelf.use(server, world);
            diary.note(actor, server, What.WORLD_USED, nameOf(wanted));
            if (online) {
                fleet.restartWithOtherWorld(id);
            }
        }
        return shelf.all(server);
    }

    /** Returns at once. The server is backed up before, so that the world is not lost. */
    public JobNow delete(Actor actor, ServerId id, WorldId world) {
        actor.requireAdmin();
        if (one(server(id), world).inUse()) {
            throw new ChunkyardException(ErrorCode.WORLD_IN_USE);
        }
        return runner.start(JobKind.DELETE_WORLD, Optional.of(id), Optional.of(world.value()), Optional.of(actor.name()));
    }

    /** Empty for the first world, as long as nobody has named it. */
    private static String nameOf(World world) {
        return world.name().orElse("");
    }

    private Server server(ServerId id) {
        return fleet.now(id).server();
    }

    private World one(Server server, WorldId id) {
        return shelf.all(server).stream()
                .filter(world -> world.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.WORLD_NOT_FOUND));
    }

    private static String valid(String name) {
        String stripped = name.strip();
        if (!isName(stripped)) {
            throw new ChunkyardException(ErrorCode.WORLD_NAME_INVALID);
        }
        return stripped;
    }

    static boolean isName(String text) {
        return NAME.matcher(text).matches();
    }
}
