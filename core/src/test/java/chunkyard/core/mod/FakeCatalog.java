package chunkyard.core.mod;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.mod.Release.Jar;
import chunkyard.core.mod.port.ModCatalog;
import chunkyard.core.server.FakeReleases;
import chunkyard.core.server.ServerKind;

/** The content of every file is the project and the number of the release. */
public final class FakeCatalog implements ModCatalog {

    private final Map<String, Release> newest = new LinkedHashMap<>();
    private final Map<String, Release> bySha1 = new LinkedHashMap<>();
    /** By version of Minecraft and project, where it is not the same for all versions. Without a release if there is none. */
    private final Map<String, Optional<Release>> special = new LinkedHashMap<>();
    public volatile boolean offline;
    public volatile boolean downloadsFail;
    /** What happens elsewhere while somebody waits for the next answer about files. */
    private Runnable meanwhile = () -> {
    };

    public void meanwhile(Runnable happens) {
        meanwhile = happens;
    }

    public Release offers(String project, int number, Friends friends, List<String> needs, List<String> conflicts) {
        String content = project + " " + number;
        Release release = new Release(project, project + "-" + number, "The " + project, String.valueOf(number),
                Maturity.RELEASE, Playground.START.plus(Duration.ofDays(number)), friends, needs, conflicts,
                "https://mods.example.com/" + project, new Jar(project + "-" + number + ".jar", content,
                        FakeReleases.sha1(content), "", content.length()));
        newest.put(project, release);
        bySha1.put(release.jar().sha1(), release);
        return release;
    }

    /** For this version of Minecraft, there is still or already another release than for the others. */
    public void offersFor(String version, Release release) {
        special.put(version + " " + release.project(), Optional.of(release));
    }

    public void offersNothingFor(String version, String project) {
        special.put(version + " " + project, Optional.empty());
    }

    public Release offers(String project, int number, String... needs) {
        return offers(project, number, Friends.NEED_IT, List.of(needs), List.of());
    }

    @Override
    public Source source() {
        return Source.MODRINTH;
    }

    @Override
    public List<Offer> search(Target target, String words, int skip) {
        requireOnline();
        return newest.values().stream()
                .filter(release -> release.project().contains(words))
                .skip(skip)
                .map(release -> new Offer(release.project(), release.name(), "", Optional.of(release.friends()), 1,
                        release.page()))
                .toList();
    }

    @Override
    public Optional<Release> newest(Target target, String project) {
        requireOnline();
        return special.getOrDefault(target.version() + " " + project, Optional.ofNullable(newest.get(project)));
    }

    @Override
    public Map<String, Release> recognise(ServerKind kind, Collection<String> sha1s) {
        requireOnline();
        Runnable now = meanwhile;
        meanwhile = () -> {
        };
        now.run();
        return sha1s.stream().filter(bySha1::containsKey).collect(Collectors.toMap(sha1 -> sha1, bySha1::get));
    }

    @Override
    public Map<String, Release> fitting(Target target, Collection<Release> releases) {
        requireOnline();
        return releases.stream()
                .flatMap(release -> newest(target, release.project()).stream())
                .collect(Collectors.toMap(Release::project, release -> release));
    }

    @Override
    public String news(String release) {
        return "What is new in " + release;
    }

    @Override
    public Optional<byte[]> picture(String project) {
        return Optional.empty();
    }

    @Override
    public InputStream download(Jar jar) {
        if (downloadsFail) {
            throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED);
        }
        requireOnline();
        return new ByteArrayInputStream(jar.address().getBytes(StandardCharsets.UTF_8));
    }

    private void requireOnline() {
        if (offline) {
            throw new ChunkyardException(ErrorCode.MODS_UNREACHABLE);
        }
    }
}
