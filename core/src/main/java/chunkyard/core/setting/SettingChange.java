package chunkyard.core.setting;

import java.time.Instant;

/** Somebody changed a setting. */
public record SettingChange(Setting setting, String before, String after, String by, Instant at) {
}
