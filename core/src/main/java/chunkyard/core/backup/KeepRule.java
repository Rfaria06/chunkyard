package chunkyard.core.backup;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Keeps the last 12 backups of a server, then the newest of each day for 7 days and of each week for 4 weeks. Only
 * days with a backup count, so a server nobody plays on keeps what it has. Backups with a name are always kept.
 */
final class KeepRule {

    private static final int NEWEST = 12;
    private static final int DAYS = 7;
    private static final int WEEKS = 4;

    private KeepRule() {
    }

    static List<Backup> surplus(Collection<Backup> backups, ZoneId zone) {
        List<Backup> older = backups.stream()
                .filter(backup -> backup.name().isEmpty())
                .sorted(Comparator.comparing(Backup::at).reversed())
                .skip(NEWEST)
                .toList();
        List<Backup> surplus = new ArrayList<>();
        Set<LocalDate> days = new HashSet<>();
        Set<Integer> weeks = new HashSet<>();
        for (Backup backup : older) {
            LocalDate day = LocalDate.ofInstant(backup.at(), zone);
            int week = day.get(IsoFields.WEEK_BASED_YEAR) * 100 + day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
            boolean keep = days.size() < DAYS || days.contains(day)
                    ? days.add(day)
                    : (weeks.size() < WEEKS && weeks.add(week));
            if (!keep) {
                surplus.add(backup);
            }
        }
        return surplus;
    }
}
