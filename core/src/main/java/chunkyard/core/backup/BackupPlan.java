package chunkyard.core.backup;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.installation.port.Settings;

/** How often servers are backed up, and how long that is kept. It is the same for all servers. */
public final class BackupPlan {

    static final List<Integer> POSSIBLE_HOURS = List.of(1, 2, 6);
    private static final String HOURS = "backup.hours";
    private static final int USUAL_HOURS = 2;
    private static final String KEEPING = "backup.keeping";

    private final Settings settings;

    public BackupPlan(Settings settings) {
        this.settings = settings;
    }

    int hours() {
        return settings.get(HOURS).map(Integer::valueOf).orElse(USUAL_HOURS);
    }

    void setHours(int hours) {
        if (!POSSIBLE_HOURS.contains(hours)) {
            throw new ChunkyardException(ErrorCode.INTERVAL_INVALID);
        }
        settings.set(HOURS, String.valueOf(hours));
    }

    Keeping keeping() {
        Optional<String> chosen = settings.get(KEEPING);
        return Arrays.stream(Keeping.values()).filter(one -> chosen.equals(Optional.of(one.name()))).findFirst()
                .orElse(Keeping.MONTH);
    }

    void setKeeping(Keeping keeping) {
        settings.set(KEEPING, keeping.name());
    }
}
