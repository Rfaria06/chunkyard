package chunkyard.core.mod;

import java.io.InputStream;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.port.ModCatalog;
import chunkyard.core.mod.port.ModCatalog.Target;
import chunkyard.core.server.ServerKind;

/** All the places that mods come from, as if they were one. Every mod says in its name which of them knows it. */
public final class ModCatalogs {

    private final Map<Source, ModCatalog> catalogs = new EnumMap<>(Source.class);

    public ModCatalogs(Collection<ModCatalog> catalogs) {
        catalogs.forEach(catalog -> this.catalogs.put(catalog.source(), catalog));
    }

    private ModCatalog of(Source source) {
        ModCatalog catalog = catalogs.get(source);
        if (catalog == null) {
            throw new ChunkyardException(ErrorCode.SOURCE_NOT_CONNECTED);
        }
        return catalog;
    }

    List<Offer> search(Source source, Target target, String words, int skip) {
        return of(source).search(target, words, skip);
    }

    Optional<Release> newest(Target target, String project) {
        return of(Source.of(project)).newest(target, project);
    }

    /** Only Modrinth finds a mod by its file. */
    Map<String, Release> recognise(ServerKind kind, Collection<String> sha1s) {
        return of(Source.MODRINTH).recognise(kind, sha1s);
    }

    /** What comes from a place that is not connected anymore is missing in the answer. */
    Map<String, Release> fitting(Target target, Collection<Release> releases) {
        Map<String, Release> fitting = new HashMap<>();
        releases.stream().collect(Collectors.groupingBy(Release::source)).forEach((source, some) -> {
            try {
                fitting.putAll(of(source).fitting(target, some));
            } catch (ChunkyardException e) {
                if (e.code() != ErrorCode.SOURCE_NOT_CONNECTED) {
                    throw e;
                }
            }
        });
        return fitting;
    }

    String news(Release release) {
        return of(release.source()).news(release.id());
    }

    Optional<byte[]> picture(String project) {
        return of(Source.of(project)).picture(project);
    }

    InputStream download(Release.Jar jar) {
        return of(Source.of(jar.address())).download(jar);
    }
}
