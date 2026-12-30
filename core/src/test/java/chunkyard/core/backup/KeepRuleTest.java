package chunkyard.core.backup;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import chunkyard.core.backup.Backup.Reason;
import chunkyard.core.backup.Backup.ServerThen;
import chunkyard.core.backup.Backup.UsedWorld;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;

class KeepRuleTest {

    private static final Instant NOW = Instant.parse("2026-12-29T20:00:00Z");
    private static final ServerId SERVER = new ServerId(UUID.randomUUID());

    @Test
    void keepsTheLastTwelveThenOneADayAndThenOneAWeek() {
        // Every 2 hours for 100 days.
        List<Backup> all = IntStream.range(0, 1200).mapToObj(i -> backup(NOW.minus(Duration.ofHours(2L * i)))).toList();

        List<Instant> kept = kept(all);

        assertThat(kept).hasSize(12 + 7 + 4);
        assertThat(kept.subList(0, 12)).containsExactlyElementsOf(all.subList(0, 12).stream().map(Backup::at).toList());
        assertThat(kept.subList(12, 19)).extracting(Instant::toString).containsExactly(
                "2026-12-28T20:00:00Z", "2026-12-27T22:00:00Z", "2026-12-26T22:00:00Z", "2026-12-25T22:00:00Z",
                "2026-12-24T22:00:00Z", "2026-12-23T22:00:00Z", "2026-12-22T22:00:00Z");
        assertThat(kept.subList(19, 23)).extracting(Instant::toString).containsExactly(
                "2026-12-21T22:00:00Z", "2026-12-20T22:00:00Z", "2026-12-13T22:00:00Z", "2026-12-06T22:00:00Z");
    }

    @Test
    void cleaningUpAgainChangesNothing() {
        List<Backup> all = IntStream.range(0, 1200).mapToObj(i -> backup(NOW.minus(Duration.ofHours(2L * i)))).toList();
        List<Backup> once = new ArrayList<>(all);
        once.removeAll(Keeping.MONTH.rule().surplus(once, ZoneOffset.UTC));

        assertThat(Keeping.MONTH.rule().surplus(once, ZoneOffset.UTC)).isEmpty();
    }

    @Test
    void aServerNobodyPlaysOnKeepsWhatItHas() {
        List<Backup> old = IntStream.range(0, 12).mapToObj(i -> backup(NOW.minus(Duration.ofDays(400 + i)))).toList();

        assertThat(Keeping.MONTH.rule().surplus(old, ZoneOffset.UTC)).isEmpty();
    }

    @Test
    void aNameKeepsABackupForever() {
        List<Backup> all = new ArrayList<>(
                IntStream.range(0, 200).mapToObj(i -> backup(NOW.minus(Duration.ofHours(i)))).toList());
        Backup castle = backup(NOW.minus(Duration.ofDays(300))).named(Optional.of("The castle is finished"));
        all.add(castle);

        assertThat(kept(all)).contains(castle.at());
    }

    private static List<Instant> kept(List<Backup> all) {
        List<Backup> kept = new ArrayList<>(all);
        kept.removeAll(Keeping.MONTH.rule().surplus(all, ZoneOffset.UTC));
        return kept.stream().map(Backup::at).toList();
    }

    private static Backup backup(Instant at) {
        return new Backup(new BackupId(UUID.randomUUID()), SERVER, at, Reason.PLAYED,
                new UsedWorld("world", Optional.empty()), 1, Optional.empty(),
                Optional.empty(), Optional.empty(), 0, false, new ServerThen(ServerKind.VANILLA, "26.4.1", 25, Duration.ZERO,
                Optional.empty()));
    }
}
