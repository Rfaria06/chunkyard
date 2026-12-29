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

/** The content of every file is the project and the number of the release. */
final class FakeCatalog implements ModCatalog {

    private final Map<String, Release> newest = new LinkedHashMap<>();
    private final Map<String, Release> bySha1 = new LinkedHashMap<>();
    boolean offline;
    boolean downloadsFail;

    Release offers(String project, int number, Friends friends, List<String> needs, List<String> conflicts) {
        String content = project + " " + number;
        Release release = new Release(project, project + "-" + number, "The " + project, String.valueOf(number),
                Maturity.RELEASE, Playground.START.plus(Duration.ofDays(number)), friends, needs, conflicts,
                "https://mods.example.com/" + project, new Jar(project + "-" + number + ".jar", content,
                        FakeReleases.sha1(content), "", content.length()));
        newest.put(project, release);
        bySha1.put(release.jar().sha1(), release);
        return release;
    }

    Release offers(String project, int number, String... needs) {
        return offers(project, number, Friends.NEED_IT, List.of(needs), List.of());
    }

    @Override
    public List<Offer> search(Target target, String words, int skip) {
        requireOnline();
        return newest.values().stream()
                .filter(release -> release.project().contains(words))
                .skip(skip)
                .map(release -> new Offer(release.project(), release.name(), "", release.friends(), 1, release.page()))
                .toList();
    }

    @Override
    public Optional<Release> newest(Target target, String project) {
        requireOnline();
        return Optional.ofNullable(newest.get(project));
    }

    @Override
    public Map<String, Release> recognise(Collection<String> sha1s) {
        requireOnline();
        return sha1s.stream().filter(bySha1::containsKey).collect(Collectors.toMap(sha1 -> sha1, bySha1::get));
    }

    @Override
    public Map<String, Release> newer(Target target, Collection<Release> releases) {
        requireOnline();
        return releases.stream()
                .map(release -> newest.get(release.project()))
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
