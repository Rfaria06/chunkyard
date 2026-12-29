package chunkyard.bootstrap;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.Friends;
import chunkyard.core.mod.Maturity;
import chunkyard.core.mod.ModpackOffer;
import chunkyard.core.mod.Offer;
import chunkyard.core.mod.Release;
import chunkyard.core.mod.Release.Jar;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.Topic;
import chunkyard.core.mod.port.KeyCheck;
import chunkyard.core.mod.port.ModCatalog;
import chunkyard.core.mod.port.ModpackCatalog;
import chunkyard.core.mod.port.SourceKeys;
import chunkyard.core.server.ServerKind;
import io.quarkus.test.Mock;

/**
 * Answers only with the right key, like CurseForge does. It has lanterns, which need fireflies, and nobody but a person may
 * download those. It also has the modpacks of {@link StandInModpacks}.
 */
final class StandInCurseForge {

    static final String KEY = "$2a$10$only.for.tests";

    private StandInCurseForge() {
    }

    private static void requireKey(SourceKeys keys) {
        if (!KEY.equals(keys.find(Source.CURSEFORGE)
                .orElseThrow(() -> new ChunkyardException(ErrorCode.SOURCE_NOT_CONNECTED)))) {
            throw new ChunkyardException(ErrorCode.SOURCE_KEY_WRONG);
        }
    }

    @Mock
    @ApplicationScoped
    static class Check implements KeyCheck {

        @Override
        public Source source() {
            return Source.CURSEFORGE;
        }

        @Override
        public void check(String key) {
            if (!key.equals(KEY)) {
                throw new ChunkyardException(ErrorCode.SOURCE_KEY_WRONG);
            }
        }
    }

    @Mock
    @ApplicationScoped
    static class Mods implements ModCatalog {

        private static final Map<String, Release> RELEASES = Stream.of(
                release(100, "lanterns", false, List.of("curseforge:200")), release(200, "fireflies", true, List.of()))
                .collect(Collectors.toMap(Release::project, Function.identity()));

        private final SourceKeys keys;

        Mods(SourceKeys keys) {
            this.keys = keys;
        }

        private static Release release(int project, String name, boolean byHand, List<String> needs) {
            Release like = StandInCatalog.release(name, 1, Friends.NEED_IT, needs);
            String id = "curseforge:" + project + ":7";
            return new Release("curseforge:" + project, id, like.name(), "1.1", Maturity.RELEASE,
                    Instant.parse("2026-12-01T12:00:00Z"), Friends.NEED_IT, needs, List.of(),
                    "https://example.com/" + name, new Jar(like.jar().name(), byHand ? "" : id, like.jar().sha1(), "",
                            like.jar().size()));
        }

        @Override
        public Source source() {
            return Source.CURSEFORGE;
        }

        @Override
        public List<Offer> search(Target target, String words, int skip) {
            requireKey(keys);
            Release lanterns = RELEASES.get("curseforge:100");
            return List.of(new Offer(lanterns.project(), lanterns.name(), "About lanterns", Optional.empty(), 1234,
                    lanterns.page()));
        }

        @Override
        public Optional<Release> newest(Target target, String project) {
            requireKey(keys);
            return Optional.ofNullable(RELEASES.get(project));
        }

        @Override
        public Map<String, Release> recognise(ServerKind kind, Collection<String> sha1s) {
            return Map.of();
        }

        @Override
        public Map<String, Release> fitting(Target target, Collection<Release> releases) {
            requireKey(keys);
            return releases.stream().collect(Collectors.toMap(Release::project, one -> RELEASES.get(one.project())));
        }

        @Override
        public String news(String release) {
            return "";
        }

        @Override
        public Optional<byte[]> picture(String project) {
            return Optional.empty();
        }

        @Override
        public InputStream download(Jar jar) {
            requireKey(keys);
            return new ByteArrayInputStream(StandInCatalog.jar("lanterns", 1));
        }
    }

    @Mock
    @ApplicationScoped
    @Typed(ModpackCatalog.class)
    static class Modpacks extends StandInModpacks {

        private final SourceKeys keys;

        Modpacks(SourceKeys keys) {
            this.keys = keys;
        }

        @Override
        public Source source() {
            return Source.CURSEFORGE;
        }

        @Override
        public List<ModpackOffer> search(Topic topic, Collection<String> minecraft, String words, int skip) {
            requireKey(keys);
            return super.search(topic, minecraft, SKYFORGE, skip);
        }
    }
}
