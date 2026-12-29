package chunkyard.core.mod;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.port.JarReader.Label;
import chunkyard.core.server.CheckedDownload;
import chunkyard.core.server.Server;

/**
 * Gets the files of mods from CurseForge as soon as somebody wants them. Nobody may write down what CurseForge says about a
 * mod, so from then on only its file tells what it is. It is also the only way to notice that the server has the same mod
 * from another place, because CurseForge and Modrinth do not know each other.
 */
final class ModFetch {

    private static final Logger LOG = System.getLogger(ModFetch.class.getName());

    private final ModShelf shelf;
    private final ModCatalogs catalogs;

    ModFetch(ModShelf shelf, ModCatalogs catalogs) {
        this.shelf = shelf;
        this.catalogs = catalogs;
    }

    /** What a person has to download first, because its author does not let other programs do that. */
    List<Mod> byHand(Server server, Changes changes) {
        return news(changes).stream()
                .filter(mod -> mod.release().filter(Release::isByHand).isPresent())
                .filter(mod -> shelf.uploaded(server.id(), mod).isEmpty())
                .toList();
    }

    /** Everything that CurseForge has just told about. */
    private static List<Mod> news(Changes changes) {
        return changes.wishes().values().stream().flatMap(Optional::stream)
                .filter(mod -> mod.release().filter(ModFetch::isNew).isPresent())
                .toList();
    }

    private static boolean isNew(Release release) {
        return release.source() == Source.CURSEFORGE && !release.published().equals(Instant.EPOCH);
    }

    /**
     * Returns the same changes, but with what the files say.
     *
     * @throws ChunkyardException with {@code MOD_BY_HAND} if a person has to bring some of them first, and with
     *                            {@code MOD_THERE_ALREADY} if the server has the same mod from another place
     */
    Changes fetch(Server server, List<Mod> installed, Changes changes) {
        List<Mod> news = news(changes);
        if (news.isEmpty()) {
            return changes;
        }
        if (!byHand(server, changes).isEmpty()) {
            throw new ChunkyardException(ErrorCode.MOD_BY_HAND);
        }
        Map<Mod, Label> labels = new HashMap<>();
        news.forEach(mod -> labels.put(mod, fetch(server, mod)));
        Map<String, Release> onModrinth = recognise(server, news);
        Map<String, Mod> others = new HashMap<>();
        changes.madeTo(installed).stream().filter(mod -> !labels.containsKey(mod))
                .forEach(mod -> idOf(server, mod).ifPresent(id -> others.put(id, mod)));

        // What the mods need has another name if it comes from somewhere else in the end.
        Map<String, String> names = new HashMap<>();
        Map<String, Mod> fetched = new HashMap<>();
        for (Mod mod : news) {
            Label label = labels.get(mod);
            Release release = mod.release().orElseThrow();
            Release known = onModrinth.get(mod.sha1());
            Optional<Mod> same = Optional.ofNullable(others.get(label.id())).or(() -> changes.madeTo(installed).stream()
                    .filter(other -> known != null && other.is(known.project())).findFirst());
            if (same.isPresent()) {
                if (mod.chosen()) {
                    throw new ChunkyardException(ErrorCode.MOD_THERE_ALREADY);
                }
                names.put(release.project(), same.get().release().map(Release::project).orElse(""));
                continue;
            }
            Mod described = mod.described(label);
            if (known != null) {
                names.put(release.project(), known.project());
            }
            fetched.put(mod.file(), known != null ? described.known(known) : described.known(
                    Release.noted(release.project(), release.id(), release.needs(), release.isByHand(), described)));
        }
        Changes result = changes;
        for (Mod mod : news) {
            result = result.with(result.fileBefore(mod.file()), Optional.ofNullable(fetched.get(mod.file()))
                    .map(one -> one.needing(names)), installed);
        }
        return result.stopped(changes.stopped());
    }

    private Label fetch(Server server, Mod mod) {
        String path = shelf.fetch(server.id(), mod,
                () -> new CheckedDownload(catalogs.download(mod.release().orElseThrow().jar()), mod.sha1(), _ -> {
                }));
        return shelf.label(server, path)
                .orElseGet(() -> new Label("", mod.file().replaceFirst("\\.jar$", ""), "", Friends.NEED_IT));
    }

    /** Modrinth has many of the same files. It can be asked without a key, and lets friends download them. */
    private Map<String, Release> recognise(Server server, List<Mod> mods) {
        try {
            return catalogs.recognise(server.kind(), mods.stream().map(Mod::sha1).toList());
        } catch (ChunkyardException e) {
            LOG.log(Level.WARNING, "Could not find out whether Modrinth has the same files", e);
            return Map.of();
        }
    }

    private Optional<String> idOf(Server server, Mod mod) {
        return shelf.label(server, ModShelf.pathOf(server, mod))
                .or(() -> shelf.labelOfUploaded(server, mod))
                .map(Label::id).filter(id -> !id.isEmpty());
    }
}
