package chunkyard.core.mod;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.mod.ModCheck.ByHand;
import chunkyard.core.mod.ModList.NewBuild;
import chunkyard.core.mod.ModNow.Waiting;
import chunkyard.core.mod.port.ModCatalog.Target;
import chunkyard.core.server.MemoryRange;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.port.ServerRuntime;

/**
 * Adds, updates and removes the mods or plugins of a server. All of it counts from the next start, because a running
 * server cannot follow. {@link ModChanges} then makes the changes and takes them back if they do not work.
 */
@UseCase
public final class ManageMods {

    private final ServerFleet fleet;
    private final ModShelf shelf;
    private final ModCatalogs catalog;
    private final ServerPrograms programs;
    private final ServerRuntime runtime;
    private final Diary diary;
    private final ModFetch fetch;
    /** So that two people do not plan with the same state. */
    private final Map<ServerId, Object> planning = new ConcurrentHashMap<>();

    public ManageMods(ServerFleet fleet, ModShelf shelf, ModCatalogs catalog, ServerPrograms programs, ServerRuntime runtime,
            Diary diary) {
        this.fleet = fleet;
        this.shelf = shelf;
        this.catalog = catalog;
        this.programs = programs;
        this.runtime = runtime;
        this.diary = diary;
        this.fetch = new ModFetch(shelf, catalog);
    }

    /** By name, together with what somebody has asked for but is not there yet. */
    public ModList list(Actor actor, ServerId id) {
        actor.requireHelper(id);
        return list(server(id));
    }

    private ModList list(Server server) {
        List<Mod> installed = shelf.installed(server);
        Changes changes = shelf.changes(server.id());
        Updates updates = shelf.updates(server);
        List<Mod> later = changes.madeTo(installed);
        List<ModNow> mods = new ArrayList<>();
        Set<Mod> needed = ModPlan.neededByFriends(later);
        installed.forEach(mod -> mods.add(now(mod, changes, updates, later, needed)));
        changes.wishes().forEach((file, wish) -> {
            if (wish.isPresent() && installed.stream().noneMatch(mod -> mod.file().equals(file))) {
                mods.add(new ModNow(ModId.of(file), wish.get(), friends(wish.get(), needed), Optional.of(Waiting.ADD),
                        Optional.empty(), Optional.empty(), namesOf(ModPlan.thoseWhoNeed(wish.get(), later))));
            }
        });
        Optional<String> build = programs.build(server.id());
        return new ModList(mods, build,
                updates.software().filter(newest -> build.isPresent() && !newest.equals(build.get()))
                        .map(newest -> new NewBuild(newest, changes.software())),
                !changes.isEmpty(), changes.stopped(), shelf.setback(server.id()),
                fleet.notLoaded(server.id()), updates.lookedAt(), moreMemory(server, later));
    }

    /** Empty if the server has enough, or if this computer cannot give it more. */
    private OptionalInt moreMemory(Server server, List<Mod> later) {
        if (!server.kind().changesTheGameOfFriends()) {
            return OptionalInt.empty();
        }
        try {
            int suiting = MemoryRange.on(runtime.memory()).suiting((int) later.stream().filter(Mod::on).count());
            return suiting > server.memory() ? OptionalInt.of(suiting) : OptionalInt.empty();
        } catch (ChunkyardException e) {
            // Nothing can run right now, so nobody has to think about that.
            return OptionalInt.empty();
        }
    }

    private static Friends friends(Mod mod, Set<Mod> needed) {
        return needed.contains(mod) ? Friends.NEED_IT : mod.friends();
    }

    private static ModNow now(Mod mod, Changes changes, Updates updates, List<Mod> later, Set<Mod> needed) {
        Optional<Mod> wish = changes.wishes().getOrDefault(mod.file(), Optional.of(mod));
        Optional<Waiting> waiting = wish.map(wanted -> !wanted.sha1().equals(mod.sha1()) ? Waiting.UPDATE
                : wanted.on() == mod.on() ? null : wanted.on() ? Waiting.TURN_ON : Waiting.TURN_OFF);
        if (wish.isEmpty()) {
            waiting = Optional.of(Waiting.REMOVE);
        }
        return new ModNow(ModId.of(mod.file()), mod, friends(wish.orElse(mod), needed), waiting,
                waiting.filter(Waiting.UPDATE::equals).flatMap(_ -> wish).map(Mod::number),
                waiting.isPresent() ? Optional.empty() : updates.of(mod, later),
                wish.map(wanted -> namesOf(ModPlan.thoseWhoNeed(wanted, later))).orElse(List.of()));
    }

    private static List<String> namesOf(List<Mod> mods) {
        return mods.stream().map(Mod::name).toList();
    }

    /** What fits this server, each with whether the server has it or is about to get it. */
    public List<Found> search(Actor actor, ServerId id, Source source, String words, int skip) {
        actor.requireAdmin();
        Server server = server(id);
        List<Mod> later = shelf.changes(id).madeTo(shelf.installed(server));
        return catalog.search(source, Target.of(server), words.strip(), Math.max(0, skip)).stream()
                .map(offer -> new Found(offer, later.stream().anyMatch(mod -> mod.is(offer.project()))))
                .toList();
    }

    /** @param there whether the server has it already, or gets it with the next start */
    public record Found(Offer offer, boolean there) {
    }

    /** Says what would happen if somebody added a mod or got its update, and changes nothing. */
    public ModCheck check(Actor actor, ServerId id, String project) {
        actor.requireAdmin();
        return check(server(id), project);
    }

    private ModCheck check(Server server, String project) {
        ModPlan plan = plan(server);
        List<Mod> added = addOrUpdate(server, plan, project);
        Mod mod = plan.mods().stream().filter(one -> one.is(project)).findFirst().orElseThrow();
        return new ModCheck(mod.name(), mod.friends(),
                namesOf(added.stream().filter(one -> !one.is(project)).toList()), namesOf(plan.conflictsOf(added)),
                fetch.byHand(server, plan.changes()).stream()
                        .map(one -> new ByHand(one.name(), one.release().orElseThrow().jar().name(),
                                one.release().orElseThrow().page()))
                        .toList());
    }

    private List<Mod> addOrUpdate(Server server, ModPlan plan, String project) {
        Optional<Mod> there = plan.mods().stream().filter(mod -> mod.is(project)).findFirst();
        Optional<Release> newer = there.flatMap(mod -> shelf.updates(server).of(mod, plan.mods()));
        if (newer.isEmpty()) {
            return plan.add(project);
        }
        plan.update(there.get(), newer.get());
        return plan.mods().stream().filter(mod -> mod.is(project)).toList();
    }

    /**
     * Takes a file that only a person can download, for a mod that somebody wants to add or update.
     *
     * @throws ChunkyardException with {@code MOD_FILE_OTHER} if it is not one of those that {@link #check} names
     */
    public ModCheck bring(Actor actor, ServerId id, String project, InputStream content) {
        actor.requireAdmin();
        Server server = server(id);
        ModPlan plan = plan(server);
        addOrUpdate(server, plan, project);
        shelf.bring(id, fetch.byHand(server, plan.changes()), content);
        return check(server, project);
    }

    /** Adds the newest version that fits, with everything it needs. */
    public ModList add(Actor actor, ServerId id, String project) {
        return change(actor, id, What.MOD_ADDED, true, plan -> {
            requireNoConflict(plan, plan.add(project));
            return plan.mods().stream().filter(mod -> mod.is(project)).findFirst().map(Mod::name).orElse("");
        });
    }

    /**
     * Adds a file. If it is another version of a mod that is there, it takes the place of that one.
     *
     * @param name of the file
     */
    public ModList upload(Actor actor, ServerId id, String name, InputStream content) {
        actor.requireAdmin();
        Server server = server(id);
        String file = fileName(name);
        return shelf.whileFilesArrive(id, () -> {
            Mod mod = shelf.upload(server, file, content);
            return change(actor, id, What.MOD_ADDED, true, plan -> {
                requireNoConflict(plan, plan.add(mod));
                return mod.name();
            });
        });
    }

    /** Without anything that could lead somewhere else, or that some system does not allow. */
    private static String fileName(String name) {
        String plain = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1)
                .replaceAll("[^\\w .+()\\[\\]-]", "_").replaceFirst("^\\.+", "");
        if (!plain.endsWith(".jar") || plain.length() > 150) {
            throw new ChunkyardException(ErrorCode.MOD_FILE_WRONG);
        }
        return plain;
    }

    public ModList update(Actor actor, ServerId id, ModId mod) {
        return change(actor, id, What.MOD_UPDATED, true, plan -> {
            Mod now = find(plan, mod);
            plan.update(now, updateOf(server(id), now, plan.mods()));
            return now.name();
        });
    }

    /** Updates everything that can be updated, also what loads the mods. */
    public ModList updateAll(Actor actor, ServerId id) {
        return change(actor, id, What.MODS_UPDATED, true, plan -> {
            Updates updates = shelf.updates(server(id));
            for (Mod mod : plan.mods()) {
                updates.of(mod, plan.mods()).filter(newest -> !newest.isByHand())
                        .ifPresent(newest -> plan.updateIfPossible(mod, newest));
            }
            return "";
        });
    }

    /** Only updates what loads the mods. */
    public ModList updateSoftware(Actor actor, ServerId id) {
        return change(actor, id, What.MOD_UPDATED, true, _ -> server(id).kind().name());
    }

    private Release updateOf(Server server, Mod mod, List<Mod> all) {
        return shelf.updates(server).of(mod, all).orElseThrow(() -> new ChunkyardException(ErrorCode.MOD_NOT_FOUND));
    }

    /** What its makers say is new in the version that is waiting for it, in Markdown. */
    public String news(Actor actor, ServerId id, ModId mod) {
        actor.requireAdmin();
        Server server = server(id);
        ModPlan plan = plan(server);
        return catalog.news(updateOf(server, find(plan, mod), plan.mods()));
    }

    /** What only this one needed goes as well. */
    public ModList remove(Actor actor, ServerId id, ModId mod) {
        return change(actor, id, What.MOD_REMOVED, false, plan -> {
            Mod gone = find(plan, mod);
            plan.remove(gone);
            return gone.name();
        });
    }

    /** A mod that is turned off stays on the server, but does nothing. */
    public ModList turn(Actor actor, ServerId id, ModId mod, boolean on) {
        return change(actor, id, on ? What.MOD_TURNED_ON : What.MOD_TURNED_OFF, false, plan -> {
            Mod turned = find(plan, mod);
            plan.turn(turned, on);
            return turned.name();
        });
    }

    /** Leaves a mod as it is, although somebody wanted something else for the next start. */
    public ModList leave(Actor actor, ServerId id, ModId mod) {
        return change(actor, id, false, plan -> plan.leave(plan.changes().wishes().keySet().stream()
                .filter(file -> ModId.of(file).equals(mod))
                .findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.MOD_NOT_FOUND))));
    }

    /** Leaves everything as it is. */
    public ModList leaveAll(Actor actor, ServerId id) {
        actor.requireAdmin();
        Server server = server(id);
        synchronized (planning(id)) {
            shelf.wait(id, Changes.NONE);
            shelf.forgetSetback(id);
        }
        return list(server);
    }

    /** Tries everything once more with the next start, although the server did not get through the last one. */
    public ModList tryAgain(Actor actor, ServerId id) {
        return change(actor, id, false, plan -> {
        });
    }

    /** Empty if it has none. */
    public Optional<byte[]> picture(Actor actor, String project) {
        actor.requireHelper();
        return catalog.picture(project);
    }

    /** @param change makes the change and returns the name of what was changed */
    private ModList change(Actor actor, ServerId id, What what, boolean software, Function<ModPlan, String> change) {
        String[] name = new String[1];
        ModList list = change(actor, id, software, plan -> name[0] = change.apply(plan));
        diary.note(actor, server(id), what, name[0]);
        return list;
    }

    /** @param software whether what loads the mods is brought up to date as well, because new mods can need that */
    private ModList change(Actor actor, ServerId id, boolean software, Consumer<ModPlan> change) {
        actor.requireAdmin();
        Server server = server(id);
        synchronized (planning(id)) {
            ModPlan plan = plan(server);
            change.accept(plan);
            Changes changes = fetch.fetch(server, shelf.installed(server), plan.changes());
            boolean anything = !changes.wishes().isEmpty();
            shelf.wait(id, changes.software(changes.software() && anything || software).by(actor.name()).stopped(false));
            shelf.forgetSetback(id);
        }
        return list(server);
    }

    private Object planning(ServerId id) {
        return planning.computeIfAbsent(id, _ -> new Object());
    }

    private ModPlan plan(Server server) {
        return new ModPlan(catalog, Target.of(server), shelf.installed(server), shelf.changes(server.id()));
    }

    private static Mod find(ModPlan plan, ModId id) {
        return plan.find(id).orElseThrow(() -> new ChunkyardException(ErrorCode.MOD_NOT_FOUND));
    }

    private static void requireNoConflict(ModPlan plan, List<Mod> added) {
        if (!plan.conflictsOf(added).isEmpty()) {
            throw new ChunkyardException(ErrorCode.MOD_CONFLICT);
        }
    }

    private Server server(ServerId id) {
        Server server = fleet.now(id).server();
        if (server.kind() == ServerKind.VANILLA) {
            throw new ChunkyardException(ErrorCode.MODS_IMPOSSIBLE);
        }
        return server;
    }
}
