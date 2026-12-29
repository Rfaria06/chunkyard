package chunkyard.core.backup;

/**
 * Where backups are kept.
 *
 * @param name         what a person would look for, such as a folder
 * @param besideWorlds whether one broken disk would take the backups and the worlds
 */
public record BackupPlace(String name, boolean besideWorlds) {
}
