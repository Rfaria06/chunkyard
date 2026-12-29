package chunkyard.core.backup;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import chunkyard.core.backup.Backup.Reason;
import chunkyard.core.backup.Backup.ServerThen;
import chunkyard.core.backup.Backup.UsedWorld;
import chunkyard.core.job.JobResult;
import chunkyard.core.job.JobRunner.Progress;
import chunkyard.core.server.MinecraftVersion;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.world.WorldShelf;

/**
 * Saves a server before something happens to it, and brings it back. The files of the server have to stand still. It
 * checks no permissions, so it is only for the use cases.
 */
public final class SafetyNet {

    private final BackupVault vault;
    private final WorldShelf shelf;
    private final ServerPrograms programs;
    private final InstantSource clock;

    public SafetyNet(BackupVault vault, WorldShelf shelf, ServerPrograms programs, InstantSource clock) {
        this.vault = vault;
        this.shelf = shelf;
        this.programs = programs;
        this.clock = clock;
    }

    /** @param madeBy the name of the person who wants to change something */
    public BackupId saveBefore(Server server, Reason reason, Optional<String> madeBy, Progress progress) {
        Backup draft = draft(server, server.played(), reason, 0, madeBy, Optional.empty());
        vault.save(draft, server, progress);
        return draft.id();
    }

    JobResult save(ServerNow now, Reason reason, Optional<String> madeBy, Optional<Instant> wentTo, Progress progress) {
        return vault.save(draft(now.server(), now.playedUntil(clock.instant()), reason, now.status().players().size(),
                madeBy, wentTo), now.server(), progress);
    }

    private Backup draft(Server server, Duration played, Reason reason, int playing, Optional<String> madeBy,
            Optional<Instant> wentTo) {
        String world = shelf.inUse(server.id());
        return new Backup(new BackupId(UUID.randomUUID()), server.id(), clock.instant(), reason,
                new UsedWorld(world, shelf.nameOf(server.id(), world)), playing, madeBy, wentTo, Optional.empty(), 0,
                false,
                new ServerThen(server.kind(), server.version(), server.java(), played, programs.modpack(server.id())));
    }

    /** The server as it was right before it got a newer version of Minecraft for the last time. */
    public Optional<Backup> beforeLastUpgrade(Server server) {
        return vault.of(server.id()).stream()
                .filter(backup -> backup.reason() == Reason.BEFORE_UPGRADE && !backup.damaged())
                .filter(backup -> !new MinecraftVersion(backup.then().version()).isAtLeast(server.version()))
                .findFirst();
    }

    /** The server as it was right before it got another version of its modpack for the last time. */
    public Optional<Backup> beforeLastModpack(Server server) {
        Optional<String> now = programs.modpack(server.id());
        return vault.of(server.id()).stream()
                .filter(backup -> backup.reason() == Reason.BEFORE_MODPACK_UPDATE && !backup.damaged())
                .filter(backup -> now.isPresent() && !backup.then().modpack().equals(now))
                .findFirst();
    }

    /** About how many bytes the next backup of a server takes on the disk with the servers. */
    public long roomFor(Server server) {
        if (!vault.place().besideWorlds()) {
            return 0;
        }
        Instant last = vault.of(server.id()).stream().findFirst().map(Backup::at).orElse(Instant.EPOCH);
        return vault.sizeSince(server.id(), last);
    }

    /**
     * Worlds that were not in use then stay as they are.
     *
     * @return the server as it is now, with the version of Minecraft from then
     */
    public Server goBackTo(Server server, BackupId id, Progress progress) {
        Backup backup = vault.get(server.id(), id);
        List<String> otherWorlds = shelf.names(server.id()).stream()
                .filter(folder -> !folder.equals(backup.world().folder()))
                .flatMap(folder -> WorldShelf.foldersOf(folder).stream())
                .toList();
        vault.putBack(backup, otherWorlds, progress);
        return server.madeOf(backup.then().kind(), backup.then().version(), backup.then().java());
    }
}
