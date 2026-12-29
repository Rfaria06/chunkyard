package chunkyard.core.backup;

import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import chunkyard.core.backup.Backup.Reason;
import chunkyard.core.backup.Backup.UsedWorld;
import chunkyard.core.job.JobResult;
import chunkyard.core.job.JobRunner.Progress;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.world.WorldShelf;

/**
 * Saves a server before something happens to it, and brings it back. The files of the server have to stand still. It
 * checks no permissions, so it is only for the use cases.
 */
public final class SafetyNet {

    private final BackupVault vault;
    private final WorldShelf shelf;
    private final InstantSource clock;

    public SafetyNet(BackupVault vault, WorldShelf shelf, InstantSource clock) {
        this.vault = vault;
        this.shelf = shelf;
        this.clock = clock;
    }

    /** @param madeBy the name of the person who wants to change something */
    public BackupId saveBefore(Server server, Reason reason, Optional<String> madeBy, Progress progress) {
        Backup draft = draft(server, reason, 0, madeBy, Optional.empty());
        vault.save(draft, server, progress);
        return draft.id();
    }

    JobResult save(Server server, Reason reason, int playing, Optional<String> madeBy, Optional<Instant> wentTo,
            Progress progress) {
        return vault.save(draft(server, reason, playing, madeBy, wentTo), server, progress);
    }

    private Backup draft(Server server, Reason reason, int playing, Optional<String> madeBy, Optional<Instant> wentTo) {
        String world = shelf.inUse(server.id());
        return new Backup(new BackupId(UUID.randomUUID()), server.id(), clock.instant(), reason,
                new UsedWorld(world, shelf.nameOf(server.id(), world)), playing, madeBy, wentTo, Optional.empty(), 0,
                false);
    }

    public void goBackTo(ServerId server, BackupId backup, Progress progress) {
        goBackTo(vault.get(server, backup), progress);
    }

    /** Worlds that were not in use then stay as they are. */
    void goBackTo(Backup backup, Progress progress) {
        List<String> otherWorlds = shelf.names(backup.server()).stream()
                .filter(folder -> !folder.equals(backup.world().folder()))
                .flatMap(folder -> WorldShelf.foldersOf(folder).stream())
                .toList();
        vault.putBack(backup, otherWorlds, progress);
    }
}
