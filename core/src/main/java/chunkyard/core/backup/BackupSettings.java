package chunkyard.core.backup;

import java.util.List;

/**
 * @param hours         how much time is between two backups while people play
 * @param possibleHours what can be chosen for it
 * @param keeping       how long backups without a name are kept
 */
public record BackupSettings(BackupPlace place, int hours, List<Integer> possibleHours, Keeping keeping) {
}
