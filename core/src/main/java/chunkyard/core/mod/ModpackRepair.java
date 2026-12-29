package chunkyard.core.mod;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntConsumer;

import chunkyard.core.ChunkyardException;
import chunkyard.core.mod.StartFailure.Missing;
import chunkyard.core.mod.port.JarReader.Label;
import chunkyard.core.server.Exchange;
import chunkyard.core.server.LogLine;
import chunkyard.core.server.Server;
import chunkyard.core.server.port.ServerFolders;

/**
 * Helps a server with a new modpack through its start. Some mods only work in the game of a player although nobody says so,
 * and a server ends as soon as it finds one. It usually tells which one it was, so it can go on without that.
 */
final class ModpackRepair {

    private static final Logger LOG = System.getLogger(ModpackRepair.class.getName());

    private final ModShelf shelf;
    private final ModCatalogs catalog;
    private final ServerFolders folders;
    private final InstantSource clock;

    ModpackRepair(ModShelf shelf, ModCatalogs catalog, ServerFolders folders, InstantSource clock) {
        this.shelf = shelf;
        this.catalog = catalog;
        this.folders = folders;
        this.clock = clock;
    }

    /**
     * What to try next.
     *
     * @param off  the mods that the server goes on without
     * @param back the mods that it was started without and needs after all
     */
    record Cure(Set<Mod> off, Set<Mod> back) {
    }

    /** Empty if the server did not say anything that could help. Only mods of the modpack are touched. */
    Optional<Cure> find(Server server, List<LogLine> log) {
        StartFailure failure = new StartFailure(log);
        Set<String> onlyForPlayers = failure.onlyForPlayers();
        List<Missing> missing = failure.missing();
        if (onlyForPlayers.isEmpty() && missing.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Mod> packed = new HashMap<>();
        shelf.installed(server).stream().filter(mod -> mod.packed() && mod.on())
                .forEach(mod -> idOf(server, ModShelf.pathOf(server, mod)).ifPresent(id -> packed.put(id, mod)));
        Set<Mod> off = new LinkedHashSet<>();
        Set<Mod> back = new LinkedHashSet<>();
        onlyForPlayers.stream().filter(packed::containsKey).map(packed::get).forEach(off::add);
        for (Missing one : missing) {
            Optional<Mod> leftOut = leftOut(server, one.what(), Optional.ofNullable(packed.get(one.by())));
            leftOut.ifPresent(back::add);
            if (leftOut.isEmpty() && packed.containsKey(one.by())) {
                off.add(packed.get(one.by()));
            }
        }
        return off.isEmpty() && back.isEmpty() ? Optional.empty() : Optional.of(new Cure(off, back));
    }

    private Optional<String> idOf(Server server, String path) {
        return shelf.label(server, path).map(Label::id).filter(id -> !id.isEmpty());
    }

    /**
     * Has to look into the files, because only they say what the server calls a mod. It begins with the ones that it could
     * well be, because each of them has to be downloaded for that.
     *
     * @param by who asked for it
     */
    private Optional<Mod> leftOut(Server server, String id, Optional<Mod> by) {
        List<Mod> candidates = shelf.modpack(server.id()).map(Modpack::leftOut).orElse(List.of()).stream()
                // What the server had and could not load is no help.
                .filter(mod -> mod.on() && mod.release().isPresent())
                .sorted(Comparator.comparing((Mod mod) -> by.filter(other -> other.needs(mod)).isEmpty())
                        .thenComparing(mod -> !plain(mod.file()).contains(plain(id))))
                .toList();
        for (Mod mod : candidates) {
            try {
                String path = shelf.fetch(server.id(), mod, () -> catalog.download(mod.release().get().jar()));
                if (idOf(server, path).filter(id::equals).isPresent()) {
                    return Optional.of(mod);
                }
            } catch (ChunkyardException e) {
                LOG.log(Level.WARNING, "Could not have a look at " + mod.name(), e);
            }
        }
        return Optional.empty();
    }

    /** Files have the same names as mods, but everybody writes them in their own way. */
    private static String plain(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    void carryOut(Server server, Cure cure, IntConsumer progress) {
        Exchange exchange = new Exchange();
        List<Mod> mods = new ArrayList<>(shelf.installed(server));
        for (Mod mod : cure.off()) {
            Mod after = mod.on(false);
            exchange.remove(ModShelf.pathOf(server, mod));
            exchange.put(ModShelf.pathOf(server, after), mod.sha1(), mod.size(),
                    () -> folders.open(server.id(), ModShelf.pathOf(server, mod)).orElseThrow());
        }
        for (Mod mod : cure.back()) {
            exchange.put(ModShelf.pathOf(server, mod), mod.sha1(), mod.size(),
                    () -> shelf.uploaded(server.id(), mod).orElseThrow());
        }
        exchange.carryOut(folders, server.id(), clock, progress);
        mods.removeAll(cure.off());
        shelf.install(server.id(), mods);
        Modpack modpack = shelf.modpack(server.id()).orElseThrow();
        List<Mod> leftOut = new ArrayList<>(modpack.leftOut());
        leftOut.removeAll(cure.back());
        cure.off().forEach(mod -> leftOut.add(mod.on(false)));
        Map<String, String> files = new HashMap<>(modpack.files());
        cure.back().forEach(mod -> files.put(ModShelf.pathOf(server, mod), mod.sha1()));
        shelf.install(server.id(), new Modpack(modpack.source(), modpack.project(), modpack.release(), modpack.name(),
                modpack.number(), modpack.page(), files, leftOut));
        // Finds everything that has another name or is new.
        shelf.installed(server);
        LOG.log(Level.INFO, server.name() + " goes on without " + cure.off().stream().map(Mod::name).toList() + " and with "
                + cure.back().stream().map(Mod::name).toList());
    }
}
