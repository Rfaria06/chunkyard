package chunkyard.core.mod;

import java.util.List;
import java.util.Map;

import chunkyard.core.mod.port.ModCatalog;
import chunkyard.core.mod.port.ModCatalog.Target;
import chunkyard.core.server.Server;

/** Finds out what becomes of the mods of a server with another version of Minecraft, and changes nothing. */
public final class ModMover {

    private final ModShelf shelf;
    private final ModCatalog catalog;

    public ModMover(ModShelf shelf, ModCatalog catalog) {
        this.shelf = shelf;
        this.catalog = catalog;
    }

    /** What somebody wants to change with the next start comes along, unless the server did not start with it. */
    public ModMove look(Server server, String version) {
        return look(server, new Target(server.kind(), version));
    }

    /** What belongs to a modpack is left alone, because that brings along its own. */
    ModMove look(Server server, Target target) {
        if (server.kind().extras().isEmpty()) {
            return ModMove.NOTHING;
        }
        List<Mod> installed = shelf.installed(server);
        Changes waiting = shelf.changes(server.id());
        ModPlan plan = new ModPlan(catalog, target, installed, waiting.stopped() ? Changes.NONE : waiting);
        List<Release> releases = plan.mods().stream().filter(mod -> !mod.packed())
                .flatMap(mod -> mod.release().stream()).toList();
        List<ModFit> fits = plan.move(releases.isEmpty() ? Map.of() : catalog.fitting(target, releases));
        return new ModMove(fits, plan.changes());
    }
}
