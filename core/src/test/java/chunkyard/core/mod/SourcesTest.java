package chunkyard.core.mod;

import static chunkyard.core.Playground.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.account.AccountId;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.Diary;
import chunkyard.core.activity.InMemoryActivities;
import chunkyard.core.mod.ManageSources.SourceNow;
import chunkyard.core.mod.port.KeyCheck;
import chunkyard.core.mod.port.SourceKeys;

class SourcesTest {

    private static final Actor ALEX = new Actor(new AccountId(new UUID(0, 1)), "alex", true);
    private static final Actor ROBIN = new Actor(new AccountId(new UUID(0, 2)), "robin", false);
    private static final SourceNow MODRINTH = new SourceNow(Source.MODRINTH, false, true);

    private final Map<Source, String> stored = new EnumMap<>(Source.class);
    private final ManageSources sources = new ManageSources(new SourceKeys() {
        @Override
        public Optional<String> find(Source source) {
            return Optional.ofNullable(stored.get(source));
        }

        @Override
        public void save(Source source, String key) {
            stored.put(source, key);
        }

        @Override
        public void delete(Source source) {
            stored.remove(source);
        }
    }, List.of(new KeyCheck() {
        @Override
        public Source source() {
            return Source.CURSEFORGE;
        }

        @Override
        public void check(String key) {
            if (!key.startsWith("good")) {
                throw new ChunkyardException(ErrorCode.SOURCE_KEY_WRONG);
            }
        }
    }), new Diary(new InMemoryActivities(), () -> Instant.EPOCH));

    @Test
    void aKeyIsTriedOutBeforeItIsKept() {
        assertThat(sources.all(ALEX)).containsExactly(MODRINTH, new SourceNow(Source.CURSEFORGE, true, false));
        for (String wrong : List.of("bad", "", " ", "good\nkey", "good key")) {
            assertRefused(ErrorCode.SOURCE_KEY_WRONG, () -> sources.connect(ALEX, Source.CURSEFORGE, wrong));
        }
        assertThat(stored).isEmpty();

        assertThat(sources.connect(ALEX, Source.CURSEFORGE, " good$2a$10 \n").connected()).isTrue();
        assertThat(stored).containsExactly(Map.entry(Source.CURSEFORGE, "good$2a$10"));
        assertRefused(ErrorCode.SOURCE_KEY_WRONG, () -> sources.connect(ALEX, Source.CURSEFORGE, "bad"));
        assertThat(stored).containsEntry(Source.CURSEFORGE, "good$2a$10");
        assertRefused(ErrorCode.SOURCE_KEY_WRONG, () -> sources.connect(ALEX, Source.MODRINTH, "good"));

        assertThat(sources.disconnect(ALEX, Source.CURSEFORGE).connected()).isFalse();
        assertThat(stored).isEmpty();
    }

    @Test
    void onlyAnAdminHasToDoWithKeys() {
        assertRefused(ErrorCode.ADMIN_ONLY, () -> sources.all(ROBIN));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> sources.connect(ROBIN, Source.CURSEFORGE, "good"));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> sources.disconnect(ROBIN, Source.CURSEFORGE));
    }
}
