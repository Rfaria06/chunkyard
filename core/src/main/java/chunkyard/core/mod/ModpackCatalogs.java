package chunkyard.core.mod;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.port.ModpackCatalog;

/** All the places that modpacks come from. */
public final class ModpackCatalogs {

    private final Map<Source, ModpackCatalog> catalogs = new EnumMap<>(Source.class);

    public ModpackCatalogs(Collection<ModpackCatalog> catalogs) {
        catalogs.forEach(catalog -> this.catalogs.put(catalog.source(), catalog));
    }

    ModpackCatalog of(Source source) {
        ModpackCatalog catalog = catalogs.get(source);
        if (catalog == null) {
            throw new ChunkyardException(ErrorCode.MODPACK_NOT_FOUND);
        }
        return catalog;
    }

    /** Newest first. */
    List<ModpackRelease> releases(Source source, String project) {
        return of(source).releases(project);
    }

    ModpackRelease release(Source source, String project, String id) {
        return releases(source, project).stream().filter(release -> release.id().equals(id)).findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.MODPACK_NOT_FOUND));
    }

    /** The newest finished one, or the newest of all if none is. */
    ModpackRelease newest(Source source, String project) {
        List<ModpackRelease> releases = releases(source, project);
        return releases.stream().filter(release -> release.maturity() == Maturity.RELEASE).findFirst()
                .or(() -> releases.stream().findFirst())
                .orElseThrow(() -> new ChunkyardException(ErrorCode.MODPACK_NOT_FOUND));
    }
}
