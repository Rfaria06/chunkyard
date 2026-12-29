package chunkyard.core.mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.port.ModCatalog;
import chunkyard.core.mod.port.ModCatalog.Target;

/**
 * Works out what else has to happen when somebody wants to change the mods of a server, before anything does. It starts
 * with what the server will have after its next start, and every step keeps that complete.
 */
final class ModPlan {

    private final ModCatalog catalog;
    private final Target target;
    private final List<Mod> installed;
    private Changes changes;

    ModPlan(ModCatalog catalog, Target target, List<Mod> installed, Changes changes) {
        this.catalog = catalog;
        this.target = target;
        this.installed = installed;
        this.changes = changes;
    }

    Changes changes() {
        return changes;
    }

    /** What the server will have. */
    List<Mod> mods() {
        return changes.madeTo(installed);
    }

    /** Which of the mods that are turned on do not work without this one. */
    static List<Mod> thoseWhoNeed(Mod mod, List<Mod> all) {
        return all.stream().filter(other -> other.on() && other.needs(mod)).toList();
    }

    /** What friends cannot do without, which is also what those mods need that they need. */
    static Set<Mod> neededByFriends(List<Mod> all) {
        Deque<Mod> open = new ArrayDeque<>(
                all.stream().filter(mod -> mod.on() && mod.friends() == Friends.NEED_IT).toList());
        Set<Mod> needed = new HashSet<>();
        while (!open.isEmpty()) {
            Mod mod = open.remove();
            if (needed.add(mod)) {
                all.stream()
                        .filter(other -> other.on() && other.friends() != Friends.NOTHING && mod.needs(other))
                        .forEach(open::add);
            }
        }
        return needed;
    }

    /** Which mods do not get along with these. */
    List<Mod> conflictsOf(List<Mod> some) {
        return mods().stream()
                .filter(mod -> mod.on() && some.stream().noneMatch(one -> one.file().equals(mod.file())))
                .filter(mod -> some.stream().anyMatch(mod::conflictsWith))
                .toList();
    }

    /**
     * Adds a mod with everything it needs.
     *
     * @return the new ones, first the one that was asked for. Empty if the server has it already
     */
    List<Mod> add(String project) {
        Optional<Mod> there = findOrKeep(project);
        if (there.isPresent()) {
            wish(there.get(), Optional.of(there.get().on(true)));
            return bringAlong(there.get());
        }
        Release release = newest(project);
        if (release.friends() == Friends.ONLY_THEY_USE_IT) {
            throw new ChunkyardException(ErrorCode.MOD_ONLY_FOR_PLAYERS);
        }
        return add(Mod.of(release, freeName(release), true));
    }

    /** Adds a mod that is already known, for example because somebody has uploaded it. */
    List<Mod> add(Mod mod) {
        // Another version of the same one goes, or the server would find both.
        Optional<Mod> before = mod.release().flatMap(release -> find(release.project()))
                .or(() -> mods().stream().filter(other -> other.file().equals(mod.file())).findFirst());
        if (before.isPresent()) {
            wish(before.get(), Optional.of(mod));
        } else {
            changes = changes.with(mod.file(), Optional.of(mod), installed);
        }
        List<Mod> added = new ArrayList<>(List.of(mod));
        added.addAll(bringAlong(mod));
        return added;
    }

    void update(Mod mod, Release newest) {
        Mod updated = Mod.of(newest, newest.jar().name().equals(mod.file()) ? mod.file() : freeName(newest), mod.chosen())
                .on(mod.on());
        wish(mod, Optional.of(updated));
        if (updated.on()) {
            bringAlong(updated);
        }
    }

    /** Leaves out what cannot be updated yet, because something it needs from now on is not ready. */
    void updateIfPossible(Mod mod, Release newest) {
        Changes before = changes;
        try {
            update(mod, newest);
        } catch (ChunkyardException e) {
            if (e.code() != ErrorCode.MOD_NOT_READY) {
                throw e;
            }
            changes = before;
        }
    }

    /** Also removes what only this one needed. */
    void remove(Mod mod) {
        requireNobodyNeeds(mod);
        wish(mod, Optional.empty());
        removeLeftOvers(other -> mod.needs(other));
    }

    void turn(Mod mod, boolean on) {
        if (!on) {
            requireNobodyNeeds(mod);
        }
        wish(mod, Optional.of(mod.on(on)));
        if (on) {
            bringAlong(mod);
        }
    }

    /** Lets everything about a mod stay as it is now. */
    void leave(String file) {
        List<Mod> before = mods();
        Optional<Mod> now = installed.stream().filter(mod -> mod.file().equals(file)).findFirst();
        Optional<Mod> wanted = changes.wishes().getOrDefault(file, Optional.empty());
        if (now.isEmpty() && wanted.isPresent()) {
            requireNobodyNeeds(wanted.get());
        }
        changes = changes.with(file, now, installed);
        if (now.isPresent() && now.get().on()) {
            bringAlong(now.get());
        }
        removeLeftOvers(other -> before.stream().anyMatch(mod -> mod.needs(other))
                && installed.stream().noneMatch(mod -> mod.file().equals(other.file())));
    }

    private void requireNobodyNeeds(Mod mod) {
        if (!thoseWhoNeed(mod, mods()).isEmpty()) {
            throw new ChunkyardException(ErrorCode.MOD_NEEDED);
        }
    }

    /** What nobody has chosen can go as soon as nobody needs it anymore, and then maybe what that one needed. */
    private void removeLeftOvers(Predicate<Mod> candidate) {
        Optional<Mod> leftOver = mods().stream()
                .filter(candidate)
                .filter(mod -> !mod.chosen() && mods().stream().noneMatch(other -> other.needs(mod)))
                .findFirst();
        if (leftOver.isPresent()) {
            wish(leftOver.get(), Optional.empty());
            removeLeftOvers(other -> candidate.test(other) || leftOver.get().needs(other));
        }
    }

    /** Adds or turns on everything that a mod needs, and what that needs in turn. */
    private List<Mod> bringAlong(Mod mod) {
        List<Mod> added = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Deque<String> needed = new ArrayDeque<>(needsOf(mod));
        while (!needed.isEmpty()) {
            String project = needed.remove();
            if (!seen.add(project)) {
                continue;
            }
            Optional<Mod> there = findOrKeep(project);
            if (there.isPresent()) {
                if (!there.get().on()) {
                    wish(there.get(), Optional.of(there.get().on(true)));
                }
                needed.addAll(needsOf(there.get()));
                continue;
            }
            Release release = newest(project);
            if (release.friends() != Friends.ONLY_THEY_USE_IT) {
                Mod other = Mod.of(release, freeName(release), false);
                changes = changes.with(other.file(), Optional.of(other), installed);
                added.add(other);
                needed.addAll(release.needs());
            }
        }
        return added;
    }

    private static List<String> needsOf(Mod mod) {
        return mod.release().map(Release::needs).orElse(List.of());
    }

    /** Finds a mod by the file it has now, or by the one it gets. */
    Optional<Mod> find(ModId id) {
        return changes.wishes().entrySet().stream()
                .filter(entry -> ModId.of(entry.getKey()).equals(id))
                .findFirst()
                .map(Map.Entry::getValue)
                .orElseGet(() -> mods().stream().filter(mod -> ModId.of(mod.file()).equals(id)).findFirst());
    }

    private Optional<Mod> find(String project) {
        return mods().stream().filter(mod -> mod.is(project)).findFirst();
    }

    /** Also finds a mod that was about to go, which then stays. */
    private Optional<Mod> findOrKeep(String project) {
        return find(project).or(() -> {
            Optional<Mod> leaving = installed.stream().filter(mod -> mod.is(project)).findFirst();
            leaving.ifPresent(mod -> changes = changes.with(mod.file(), leaving, installed));
            return leaving;
        });
    }

    private Release newest(String project) {
        return catalog.newest(target, project).orElseThrow(() -> new ChunkyardException(ErrorCode.MOD_NOT_READY));
    }

    /** @param mod as it would be without this wish */
    private void wish(Mod mod, Optional<Mod> wish) {
        String file = changes.wishes().entrySet().stream()
                .filter(entry -> entry.getValue().filter(wanted -> wanted.file().equals(mod.file())).isPresent())
                .map(Map.Entry::getKey)
                .findFirst().orElse(mod.file());
        // Something new that is not wanted anymore was never there.
        changes = changes.with(file, wish, installed);
    }

    private String freeName(Release release) {
        String name = release.jar().name();
        boolean taken = mods().stream().anyMatch(mod -> mod.file().equals(name))
                || installed.stream().anyMatch(mod -> mod.file().equals(name) && !mod.is(release.project()));
        return taken ? release.project() + "-" + name : name;
    }
}
