package chunkyard.core.mod;

import java.io.InputStream;
import java.time.Duration;
import java.time.InstantSource;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.backup.SafetyNet;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobNow;
import chunkyard.core.job.JobRunner;
import chunkyard.core.mod.ModpackContent.Item;
import chunkyard.core.mod.ModpackFound.Fit;
import chunkyard.core.mod.ModpackNow.Done;
import chunkyard.core.mod.port.ModCatalog.Target;
import chunkyard.core.server.CreateServer;
import chunkyard.core.server.MemoryRange;
import chunkyard.core.server.NewServer;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime;

/**
 * Finds modpacks, makes servers from them and updates them as one piece. {@link ModChanges} does the work when the server
 * starts, and takes an update back if nobody can join afterwards.
 */
@UseCase
public final class ManageModpacks {

    /** For what a server writes in its first minutes with another version. */
    private static final long SPARE_ROOM = 500_000_000;

    private final ServerFleet fleet;
    private final ServerRuntime runtime;
    private final CreateServer createServer;
    private final ServerPrograms programs;
    private final ServerFolders folders;
    private final ModpackCatalogs catalogs;
    private final ModpackInstaller installer;
    private final ModpackNews news;
    private final ModShelf shelf;
    private final ModMover mover;
    private final ModChanges changes;
    private final SafetyNet net;
    private final JobRunner runner;
    private final Diary diary;
    private final InstantSource clock;

    public ManageModpacks(ServerFleet fleet, ServerRuntime runtime, CreateServer createServer, ServerPrograms programs,
            ServerFolders folders, ModpackCatalogs catalogs, ModpackInstaller installer, ModpackNews news, ModShelf shelf,
            ModMover mover, ModChanges changes, SafetyNet net, JobRunner runner, Diary diary,
            InstantSource clock) {
        this.fleet = fleet;
        this.runtime = runtime;
        this.createServer = createServer;
        this.programs = programs;
        this.folders = folders;
        this.catalogs = catalogs;
        this.installer = installer;
        this.news = news;
        this.shelf = shelf;
        this.mover = mover;
        this.changes = changes;
        this.net = net;
        this.runner = runner;
        this.diary = diary;
        this.clock = clock;
    }

    public List<ModpackFound> search(Actor actor, Source source, Topic topic, String words, int skip) {
        actor.requireAdmin();
        List<String> versions = createServer.versions(actor);
        return catalogs.of(source).search(topic, versions, words.strip(), Math.max(0, skip)).stream()
                .map(offer -> {
                    OptionalInt memory = offer.mods().isEmpty() ? OptionalInt.empty()
                            : OptionalInt.of(MemoryRange.wishedFor(offer.mods().getAsInt()));
                    return new ModpackFound(offer, memory,
                            memory.isEmpty() ? Optional.empty() : Optional.of(fit(memory.getAsInt())));
                })
                .toList();
    }

    /** Servers that are off do not take any memory. */
    private Fit fit(int memory) {
        int taken = fleet.all().stream().map(ServerNow::server).filter(Server::wanted).mapToInt(Server::memory).sum();
        return memory <= MemoryRange.on(Math.max(0, runtime.memory() - taken)).max() ? Fit.FITS : Fit.TIGHT;
    }

    /** What a new server with the newest version of a modpack would be. */
    public ModpackDetails look(Actor actor, Source source, String project) {
        actor.requireAdmin();
        ModpackRelease release = catalogs.newest(source, project);
        ModpackContent content = catalogs.of(source).look(release);
        int mods = (int) content.items().stream().filter(item -> item.path().startsWith("mods/")).count();
        int memory = MemoryRange.wishedFor(mods);
        return new ModpackDetails(release, content, mods, Math.min(memory, MemoryRange.on(runtime.memory()).max()),
                fit(memory), content.missing());
    }

    public Optional<byte[]> picture(Actor actor, Source source, String project) {
        actor.requireHelper();
        return catalogs.of(source).picture(project);
    }

    /**
     * Makes a server from the newest version of a modpack. It is started right away, unless somebody has to download some of
     * the files by hand first, see {@link #bring}.
     *
     * @param wish without a kind and a version, because the modpack decides about them
     */
    public ServerNow create(Actor actor, NewServer wish, Source source, String project) {
        actor.requireAdmin();
        ModpackDetails details = look(actor, source, project);
        ModpackContent content = details.content();
        ServerNow created = createServer.createForModpack(actor,
                new NewServer(wish.name(), content.kind(), Optional.of(content.minecraft()),
                        OptionalInt.of(wish.memory().orElse(details.memory())), false, wish.licenceAccepted()));
        ServerId id = created.server().id();
        shelf.wish(id, new ModpackWish(source, project, details.release().id()));
        return wish.start() && details.missing().isEmpty() ? fleet.start(id) : created;
    }

    /** Empty if somebody has chosen the mods of the server one by one, or if it has none. */
    public Optional<ModpackNow> now(Actor actor, ServerId id) {
        actor.requireHelper(id);
        return now(fleet.now(id));
    }

    private Optional<ModpackNow> now(ServerNow now) {
        ServerId id = now.server().id();
        Optional<ModpackWish> wish = shelf.wish(id);
        if (wish.isPresent()) {
            ModpackRelease release = catalogs.release(wish.get().source(), wish.get().project(), wish.get().release());
            ModpackContent content = catalogs.of(release.source()).look(release);
            return Optional.of(new ModpackNow(release.source(), release.project(), content.name(), content.number(),
                    release.page(), false, 0, List.of(), installer.missing(id, content), Optional.empty(), false,
                    Optional.empty(), Optional.empty()));
        }
        return shelf.modpack(id).map(modpack -> new ModpackNow(modpack.source(), modpack.project(), modpack.name(),
                modpack.number(), modpack.page(), true,
                (int) shelf.installed(now.server()).stream().filter(mod -> mod.packed() && mod.on()).count(),
                modpack.leftOut().stream().map(Mod::name).toList(), List.of(), news.newer(id),
                news.newer(id).filter(newer -> news.isWorthTelling(id, newer)).isPresent(), last(now),
                shelf.modpackSetback(id)));
    }

    private Optional<Done> last(ServerNow now) {
        return net.beforeLastModpack(now.server()).map(backup -> {
            Duration played = now.playedUntil(clock.instant()).minus(backup.then().played());
            return new Done(backup.then().modpack().orElse(""), backup.at(), backup.madeBy(),
                    played.isNegative() ? Duration.ZERO : played);
        });
    }

    /**
     * Takes a file that the author of a mod does not let other programs download.
     *
     * @throws ChunkyardException with {@code MODPACK_FILE_WRONG} if the modpack does not need it
     */
    public ModpackNow bring(Actor actor, ServerId id, String name, InputStream content) {
        actor.requireAdmin();
        ServerNow now = fleet.now(id);
        ModpackRelease release = shelf.wish(id)
                .map(wish -> catalogs.release(wish.source(), wish.project(), wish.release()))
                .or(() -> news.newer(id))
                .orElseThrow(() -> new ChunkyardException(ErrorCode.MODPACK_NOT_FOUND));
        List<Item> missing = installer.missing(id, catalogs.of(release.source()).look(release));
        // Whatever it was called on the way here, its content tells which one it is.
        String arrived = "arrived";
        shelf.bring(id, arrived, content);
        try {
            String sha1 = shelf.sha1OfBrought(id, arrived).orElseThrow();
            Item wanted = missing.stream().filter(item -> item.checksum().equalsIgnoreCase(sha1)).findFirst()
                    .orElseThrow(() -> new ChunkyardException(ErrorCode.MODPACK_FILE_WRONG));
            shelf.bring(id, wanted.file(), shelf.brought(id, arrived).orElseThrow());
        } finally {
            shelf.removeBrought(id, arrived);
        }
        return now(now).orElseThrow(() -> new ChunkyardException(ErrorCode.MODPACK_NOT_FOUND));
    }

    /** Says what the update to the newest version would change, and changes nothing. */
    public ModpackCheck check(Actor actor, ServerId id) {
        actor.requireAdmin();
        return check(fleet.now(id).server());
    }

    private ModpackCheck check(Server server) {
        ModpackRelease release = newer(server.id());
        ModpackContent content = catalogs.of(release.source()).look(release);
        int java = programs.java(content.minecraft());
        Target target = new Target(content.kind(), content.minecraft());
        List<ModFit> mods = target.equals(Target.of(server)) ? List.of() : mover.look(server, target).mods();
        long download = release.size() + content.items().stream().mapToLong(Item::size).sum();
        return new ModpackCheck(release, content, java, mods, installer.missing(server.id(), content), folders.freeSpace(),
                download + net.roomFor(server) + SPARE_ROOM);
    }

    private ModpackRelease newer(ServerId id) {
        return news.newer(id).orElseThrow(() -> new ChunkyardException(ErrorCode.MODPACK_NOT_FOUND));
    }

    /** What its makers say is new in the version that is waiting. */
    public String news(Actor actor, ServerId id) {
        actor.requireAdmin();
        ModpackRelease release = newer(fleet.now(id).server().id());
        return catalogs.of(release.source()).news(release);
    }

    /**
     * Returns at once. Whoever is playing gets a warning, and the server is backed up before anything changes. It is started
     * for it if it was off. Mods that somebody has added and that do not fit anymore are turned off.
     */
    public ServerNow update(Actor actor, ServerId id) {
        actor.requireAdmin();
        Server server = fleet.now(id).server();
        if (changes.isTrying(id)) {
            throw new ChunkyardException(ErrorCode.UPGRADE_UNFINISHED);
        }
        ModpackCheck check = check(server);
        if (!check.missing().isEmpty()) {
            throw new ChunkyardException(ErrorCode.MODPACK_FILES_MISSING);
        }
        if (!check.hasRoom()) {
            throw new ChunkyardException(ErrorCode.DISK_FULL);
        }
        Upgrade upgrade = new Upgrade(server, ModMove.NOTHING, actor.name(), Optional.of(check.release()));
        if (!changes.want(upgrade)) {
            throw new ChunkyardException(ErrorCode.SERVER_BUSY);
        }
        // Before the server does anything, because it could already have the next one to tell about.
        shelf.forgetModpackSetback(id);
        try {
            ServerNow now = fleet.restartForModpack(id, check.content().number());
            diary.note(actor, server, What.MODPACK_UPDATED, check.content().name(),
                    shelf.modpack(id).map(Modpack::number).orElse(""), check.content().number());
            return now;
        } catch (ChunkyardException e) {
            changes.leave(upgrade);
            throw e;
        }
    }

    /** Returns at once. The server goes back to the moment right before the update, and can come back from there. */
    public JobNow undo(Actor actor, ServerId id) {
        actor.requireAdmin();
        return net.beforeLastModpack(fleet.now(id).server())
                .map(backup -> runner.start(JobKind.GO_BACK, Optional.of(id), Optional.of(backup.id().value()),
                        Optional.of(actor.name())))
                .orElseThrow(() -> new ChunkyardException(ErrorCode.UPGRADE_NOT_FOUND));
    }

    /**
     * Whoever does not want a version does not have to hear about it again and again. They still hear about the next one.
     *
     * @param wanted whether to tell people about the version that is waiting
     */
    public ModpackNow remind(Actor actor, ServerId id, boolean wanted) {
        actor.requireAdmin();
        ServerNow now = fleet.now(id);
        news.silence(id, wanted ? Optional.empty() : news.newer(id));
        shelf.forgetModpackSetback(id);
        return now(now).orElseThrow(() -> new ChunkyardException(ErrorCode.MODPACK_NOT_FOUND));
    }
}
