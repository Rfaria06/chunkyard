package chunkyard.core.mod;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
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

/** Whatever it says about a mod has "SECRET" in it, so that a test can find out where that was written down. */
final class FakeCurseForge implements ModCatalog {

    private final Map<String, Release> newest = new LinkedHashMap<>();
    private final Map<String, String> files = new HashMap<>();
    volatile boolean connected = true;

    /**
     * @param project its number
     * @param content of the file, which begins with what a server calls the mod
     * @param needs   the numbers of others
     */
    Release offers(int project, int file, String content, boolean byHand, int... needs) {
        String id = nameOf(project) + ":" + file;
        files.put(id, content);
        Release release = new Release(nameOf(project), id, "SECRET " + project, "SECRET " + file, Maturity.RELEASE,
                Playground.START.plus(Duration.ofDays(file)), Friends.NEED_IT,
                Arrays.stream(needs).mapToObj(FakeCurseForge::nameOf).toList(), List.of(),
                "https://curse.example.com/SECRET/" + file, new Jar(content.replace(' ', '-') + ".jar", byHand ? "" : id,
                        FakeReleases.sha1(content), "", content.length()));
        newest.put(release.project(), release);
        return release;
    }

    static String nameOf(int project) {
        return "curseforge:" + project;
    }

    @Override
    public Source source() {
        return Source.CURSEFORGE;
    }

    @Override
    public List<Offer> search(Target target, String words, int skip) {
        requireKey();
        return newest.values().stream().map(release -> new Offer(release.project(), release.name(), "", Optional.empty(), 1,
                release.page())).toList();
    }

    @Override
    public Optional<Release> newest(Target target, String project) {
        requireKey();
        return Optional.ofNullable(newest.get(project));
    }

    @Override
    public Map<String, Release> recognise(ServerKind kind, Collection<String> sha1s) {
        throw new UnsupportedOperationException("It cannot do that");
    }

    @Override
    public Map<String, Release> fitting(Target target, Collection<Release> releases) {
        requireKey();
        return releases.stream().map(Release::project).filter(newest::containsKey)
                .collect(Collectors.toMap(project -> project, newest::get));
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
        requireKey();
        return new ByteArrayInputStream(files.get(jar.address()).getBytes(StandardCharsets.UTF_8));
    }

    private void requireKey() {
        if (!connected) {
            throw new ChunkyardException(ErrorCode.SOURCE_NOT_CONNECTED);
        }
    }
}
