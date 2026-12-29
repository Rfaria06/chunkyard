package chunkyard.core.backup;

import java.util.UUID;

public record BackupId(UUID value) {

    @Override
    public String toString() {
        return value.toString();
    }
}
