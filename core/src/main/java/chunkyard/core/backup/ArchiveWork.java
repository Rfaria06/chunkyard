package chunkyard.core.backup;

import java.time.InstantSource;
import java.util.Optional;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.account.AccessBook;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.backup.Backup.Reason;
import chunkyard.core.job.Job;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobResult;
import chunkyard.core.job.JobRunner;
import chunkyard.core.job.JobRunner.Progress;
import chunkyard.core.server.Archived;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerRuntime;
import chunkyard.core.server.port.Servers;

/** What the jobs around the archive do. Each can begin again if Chunkyard went down in the middle. */
public final class ArchiveWork {

    /**
     * Says that the folder of a server has everything that was there last, which is newer than any backup. That happens if only
     * the database is lost.
     */
    static final String STILL_THERE = ".chunkyard/still-there";

    private final ServerFleet fleet;
    private final Servers servers;
    private final ServerRuntime runtime;
    private final ServerFolders folders;
    private final ServerPrograms programs;
    private final BackupVault vault;
    private final SafetyNet net;
    private final AccessBook access;
    private final Diary diary;
    private final InstantSource clock;

    public ArchiveWork(ServerFleet fleet, Servers servers, ServerRuntime runtime, ServerFolders folders,
            ServerPrograms programs, BackupVault vault, SafetyNet net, AccessBook access, Diary diary, InstantSource clock) {
        this.fleet = fleet;
        this.servers = servers;
        this.runtime = runtime;
        this.folders = folders;
        this.programs = programs;
        this.vault = vault;
        this.net = net;
        this.access = access;
        this.diary = diary;
        this.clock = clock;
    }

    public void teach(JobRunner runner) {
        runner.teach(JobKind.ARCHIVE, this::archive);
        runner.teach(JobKind.BRING_BACK, this::bringBack);
        runner.teach(JobKind.DELETE_SERVER, this::delete);
    }

    private JobResult archive(Job job, Progress progress) throws InterruptedException {
        ServerId id = job.server().orElseThrow();
        if (fleet.has(id)) {
            fleet.letGo(id, () -> {
                saveForGood(id, job.startedBy(), progress);
                servers.archive(id, clock.instant(), job.startedBy());
                return null;
            });
        }
        clearAway(id);
        note(job, What.SERVER_ARCHIVED, archived(id));
        return new JobResult(0, 0, vault.lastIntact(id).map(Backup::size).orElse(0L), 0);
    }

    /** From now on, this backup is all that is left of the server. So it is read once more before anything is deleted. */
    private void saveForGood(ServerId id, Optional<String> by, Progress progress) {
        for (int tries = 0; tries < 2; tries++) {
            net.save(fleet.now(id), Reason.BEFORE_ARCHIVING, by, Optional.empty(),
                    percent -> progress.reached(percent / 2));
            Backup backup = vault.of(id).getFirst();
            if (vault.verify(backup, percent -> progress.reached(50 + percent / 2))) {
                return;
            }
            // Something that was stored a while ago is broken by now. The next try stores it again.
            vault.delete(id, backup.id());
        }
        throw new ChunkyardException(ErrorCode.BACKUP_DAMAGED);
    }

    private JobResult bringBack(Job job, Progress progress) {
        ServerId id = job.server().orElseThrow();
        if (fleet.has(id)) {
            return JobResult.NOTHING;
        }
        Backup backup = vault.lastIntact(id).orElseThrow(() -> new ChunkyardException(ErrorCode.BACKUP_NOT_FOUND));
        Server server = archived(id).madeOf(backup.then().kind(), backup.then().version(), backup.then().java());
        if (folders.contains(id, STILL_THERE)) {
            server = programs.asItIs(server);
        } else {
            vault.requireIntact(backup);
            vault.bringBack(backup, progress);
        }
        fleet.takeIn(server);
        folders.delete(id, STILL_THERE);
        note(job, What.SERVER_BROUGHT_BACK, server);
        return new JobResult(0, 0, backup.size(), 0);
    }

    private Server archived(ServerId id) {
        return servers.archived().stream().map(Archived::server).filter(server -> server.id().equals(id)).findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.SERVER_NOT_FOUND));
    }

    /** The backups go first, because they are the only part that can be out of reach. */
    private JobResult delete(Job job, Progress progress) throws InterruptedException {
        ServerId id = job.server().orElseThrow();
        Server server;
        if (fleet.has(id)) {
            server = fleet.now(id).server();
            fleet.letGo(id, () -> {
                vault.deleteAll(id);
                return null;
            });
        } else {
            server = archived(id);
            vault.deleteAll(id);
        }
        progress.reached(50);
        clearAway(id);
        servers.remove(id);
        access.forget(id);
        note(job, What.SERVER_DELETED, server);
        return JobResult.NOTHING;
    }

    private void clearAway(ServerId id) {
        runtime.forget(id);
        folders.deleteAll(id);
    }

    private void note(Job job, What what, Server server) {
        diary.note(clock.instant(), job.startedBy(), Optional.of(server), what, "", "", "");
    }
}
