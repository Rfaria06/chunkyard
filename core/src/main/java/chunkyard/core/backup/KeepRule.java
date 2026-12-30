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
 * Keeps the last backups of a server, then the newest of each day for a while and after that the newest of each week. Only
 * days with a backup count, so a server nobody plays on keeps what it has. Backups with a name are always kept.
 *
 * @param newest how many of the last ones are kept
 * @param days   how many days
 * @param weeks  how many weeks
 */
record KeepRule(int newest, int days, int weeks) {

    /** For a server in the archive, which only needs the one from right before that. */
    static final KeepRule ONLY_THE_LAST = new KeepRule(1, 0, 0);

    List<Backup> surplus(Collection<Backup> backups, ZoneId zone) {
        List<Backup> older = backups.stream()
                .filter(backup -> backup.name().isEmpty())
                .sorted(Comparator.comparing(Backup::at).reversed())
                .skip(newest)
                .toList();
        List<Backup> surplus = new ArrayList<>();
        Set<LocalDate> daysKept = new HashSet<>();
        Set<Integer> weeksKept = new HashSet<>();
        for (Backup backup : older) {
            LocalDate day = LocalDate.ofInstant(backup.at(), zone);
            int week = day.get(IsoFields.WEEK_BASED_YEAR) * 100 + day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
            boolean keep = daysKept.size() < days || daysKept.contains(day)
                    ? daysKept.add(day)
                    : (weeksKept.size() < weeks && weeksKept.add(week));
            if (!keep) {
                surplus.add(backup);
            }
        }
        return surplus;
    }
}
