package chunkyard.core.backup;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobNow;
import chunkyard.core.job.JobRunner;
import chunkyard.core.server.Archived;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.Servers;

/**
 * Puts a server away when nobody plays on it anymore, and brings it back years later. The archive also has the servers that
 * are only left in the backups, for example because the database was lost.
 */
@UseCase
public final class ManageArchive {

    private static final Logger LOG = System.getLogger(ManageArchive.class.getName());

    private final ServerFleet fleet;
    private final Servers servers;
    private final ServerFolders folders;
    private final BackupVault vault;
    private final JobRunner runner;
    private final InstantSource clock;

    public ManageArchive(ServerFleet fleet, Servers servers, ServerFolders folders, BackupVault vault,
            JobRunner runner, InstantSource clock) {
        this.fleet = fleet;
        this.servers = servers;
        this.folders = folders;
        this.vault = vault;
        this.runner = runner;
        this.clock = clock;
    }

    /** The one that was archived last comes first. Empty for helpers, who have nothing to do with it. */
    public List<ArchivedServer> list(Actor actor) {
        if (!actor.admin()) {
            return List.of();
        }
        List<Archived> archived = servers.archived();
        try {
            List<ArchivedServer> all = new ArrayList<>(archived.stream()
                    .map(one -> new ArchivedServer(one.server(), one.at(), one.by(), vault.lastIntact(one.server().id()), false))
                    .toList());
            vault.servers().stream()
                    .filter(id -> !fleet.has(id) && archived.stream().noneMatch(one -> one.server().id().equals(id)))
                    .forEach(id -> vault.lastIntact(id).ifPresent(backup -> all.add(
                            new ArchivedServer(vault.describe(backup), backup.at(), Optional.empty(), Optional.of(backup), true))));
            return all;
        } catch (ChunkyardException e) {
            LOG.log(Level.WARNING, "Could not find out what the backups hold of the servers in the archive", e);
            return archived.stream()
                    .map(one -> new ArchivedServer(one.server(), one.at(), one.by(), Optional.empty(), false)).toList();
        }
    }

    /**
     * Returns at once. The server is stopped and backed up. Afterwards its folder is gone, and the backups from before that
     * have no name are cleaned up as well.
     */
    public JobNow archive(Actor actor, ServerId id) {
        actor.requireAdmin();
        return start(actor, JobKind.ARCHIVE, fleet.now(id).server().id());
    }

    /**
     * Returns at once. The server is off when it is back, exactly as it was in its last backup. If its folder is still there,
     * because only the database was lost, the server just goes on with that.
     *
     * @param licenceAccepted only matters for a server that is found in the backups, because nobody knows anymore who has
     *                        accepted Minecraft's licence terms for it
     */
    public JobNow bringBack(Actor actor, ServerId id, boolean licenceAccepted) {
        actor.requireAdmin();
        ArchivedServer archived = one(actor, id);
        if (archived.backup().isEmpty()) {
            throw new ChunkyardException(ErrorCode.BACKUP_NOT_FOUND);
        }
        if (archived.found()) {
            if (!licenceAccepted) {
                throw new ChunkyardException(ErrorCode.LICENCE_NOT_ACCEPTED);
            }
            if (!folders.files(id).isEmpty()) {
                folders.write(id, ArchiveWork.STILL_THERE, "");
            }
            servers.addToArchive(archived.server(), actor.id(), clock.instant());
        }
        return start(actor, JobKind.BRING_BACK, id);
    }

    /** Returns at once. Nothing of the server is left afterwards, not even its backups. */
    public JobNow delete(Actor actor, ServerId id) {
        actor.requireAdmin();
        if (!fleet.has(id)) {
            ArchivedServer archived = one(actor, id);
            if (archived.found()) {
                servers.addToArchive(archived.server(), actor.id(), clock.instant());
            }
        }
        return start(actor, JobKind.DELETE_SERVER, id);
    }

    /** The backup that the server would come back to. */
    public ArchivedServer one(Actor actor, ServerId id) {
        actor.requireAdmin();
        return list(actor).stream().filter(archived -> archived.server().id().equals(id)).findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.SERVER_NOT_FOUND));
    }

    /** Writes that backup as a zip that can be used without Chunkyard. */
    public void download(Actor actor, ServerId id, OutputStream out) throws IOException {
        vault.zip(one(actor, id).backup().orElseThrow(() -> new ChunkyardException(ErrorCode.BACKUP_NOT_FOUND)), out);
    }

    private JobNow start(Actor actor, JobKind kind, ServerId id) {
        return runner.start(kind, Optional.of(id), Optional.empty(), Optional.of(actor.name()));
    }
}
