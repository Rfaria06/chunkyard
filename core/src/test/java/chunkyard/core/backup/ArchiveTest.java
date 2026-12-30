package chunkyard.core.backup;

import static chunkyard.core.Playground.assertRefused;
import static chunkyard.core.Playground.await;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.backup.Backup.Reason;
import chunkyard.core.job.Job;
import chunkyard.core.job.JobEnd;
import chunkyard.core.job.JobEnd.Outcome;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobNow;
import chunkyard.core.server.LogLine;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.ServerWatcher;
import chunkyard.core.server.ViewServers;
import chunkyard.core.world.WorldShelf;

class ArchiveTest {

    private final Playground ground = new Playground();
    private final InMemoryStorage storage = new InMemoryStorage();
    private final BackupVault vault = new BackupVault(storage, ground.folders);
    private final BackupTestVault backups = new BackupTestVault(ground, vault,
            new WorldShelf(ground.folders, ground.properties), ZoneOffset.UTC);
    private final ManageArchive archive = archiveOf(ground, vault, backups);

    @AfterEach
    void close() {
        ground.close();
    }

    @Test
    void aPhaseEndsAndGoesOnYearsLater() {
        ServerId server = ground.onlineServer("26.4.1");
        ground.folders.write(server, "world/region/r.0.0.mca", "a castle");
        ground.folders.write(server, "whitelist.json", "everybody");
        ground.print(server, "Mika joined the game");
        await(() -> !ground.fleet.now(server).status().players().isEmpty());
        List<ServerId> gone = watchForGone();

        assertThat(end(archive.archive(ground.alex, server)).outcome()).isEqualTo(Outcome.DONE);

        assertThat(ground.fleet.all()).isEmpty();
        assertThat(gone).containsExactly(server);
        assertThat(ground.runtime.runs).isEmpty();
        assertThat(ground.folders.files(server)).isEmpty();
        assertThat(archive.list(ground.alex)).singleElement().satisfies(archived -> {
            assertThat(archived.server().name()).isEqualTo("One");
            assertThat(archived.by()).contains("alex");
            assertThat(archived.found()).isFalse();
            assertThat(archived.backup()).map(Backup::reason).contains(Reason.BEFORE_ARCHIVING);
        });
        assertThat(archive.list(ground.robin)).isEmpty();

        ground.runtime.now = Instant.parse("2029-06-01T12:00:00Z");
        assertThat(end(archive.bringBack(ground.alex, server, false)).outcome()).isEqualTo(Outcome.DONE);

        assertThat(archive.list(ground.alex)).isEmpty();
        assertThat(ground.state(server)).isEqualTo(ServerState.OFF);
        assertThat(ground.folders.read(server, "world/region/r.0.0.mca")).contains("a castle");
        assertThat(ground.folders.read(server, "whitelist.json")).contains("everybody");
        ground.start(server);
        assertThat(ground.activities.whats()).containsSubsequence(What.SERVER_ARCHIVED, What.SERVER_BROUGHT_BACK, What.STARTED);
    }

    @Test
    void somebodyElseMayHaveThePortMeanwhile() {
        ServerId old = ground.stoppedServer("26.4.1");
        end(archive.archive(ground.alex, old));
        ServerId other = ground.stoppedServer("26.4.1");
        assertThat(ground.fleet.now(other).server().port()).isEqualTo(25565);

        end(archive.bringBack(ground.alex, old, false));

        assertThat(ground.fleet.now(old).server().port()).isEqualTo(25566);
    }

    @Test
    void aServerWhoseBackupFailsGoesOn() {
        ServerId server = ground.onlineServer("26.4.1");
        storage.reachable = false;

        JobNow job = archive.archive(ground.alex, server);

        await(() -> ground.state(server) == ServerState.STARTING);
        assertThat(end(job).problem()).contains(ErrorCode.BACKUPS_UNREACHABLE);
        assertThat(ground.folders.files(server)).isNotEmpty();
    }

    /** The disk with the backups can have broken a file that did not change since. */
    @Test
    void whatIsStoredIsReadBeforeTheServerIsDeleted() {
        ServerId server = ground.stoppedServer("26.4.1");
        ground.folders.write(server, "world/region/r.0.0.mca", "a castle");
        end(backups.runner.start(JobKind.BACK_UP, Optional.of(server), Optional.empty(), Optional.empty()));
        storage.kept.replaceAll((name, content) -> new String(content).equals("a castle") ? "a cattle".getBytes() : content);

        end(archive.archive(ground.alex, server));
        end(archive.bringBack(ground.alex, server, false));

        assertThat(ground.folders.read(server, "world/region/r.0.0.mca")).contains("a castle");
    }

    @Test
    void whatWasNotFinishedIsDoneAgain() {
        ServerId server = ground.stoppedServer("26.4.1");
        end(archive.archive(ground.alex, server));
        // Chunkyard went down right after it had written that down.
        ground.folders.write(server, "world/level.dat", "what was still to be deleted");
        end(backups.runner.start(JobKind.ARCHIVE, Optional.of(server), Optional.empty(), Optional.empty()));
        assertThat(ground.folders.files(server)).isEmpty();
        assertThat(archive.list(ground.alex)).hasSize(1);

        end(archive.bringBack(ground.alex, server, false));
        assertThat(end(backups.runner.start(JobKind.BRING_BACK, Optional.of(server), Optional.empty(), Optional.empty()))
                .outcome()).isEqualTo(Outcome.DONE);
        assertThat(ground.fleet.all()).hasSize(1);
    }

    @Test
    void onlyTheLastBackupAndThoseWithANameStayInTheArchive() {
        ServerId server = ground.stoppedServer("26.4.1");
        for (int i = 0; i < 3; i++) {
            ground.runtime.now = ground.runtime.now.plusSeconds(60);
            end(backups.runner.start(JobKind.BACK_UP, Optional.of(server), Optional.empty(), Optional.empty()));
        }
        Backup castle = vault.of(server).get(1);
        vault.rename(server, castle.id(), Optional.of("The castle is finished"));
        ground.runtime.now = ground.runtime.now.plusSeconds(60);
        end(archive.archive(ground.alex, server));
        assertThat(vault.of(server)).hasSize(4);

        end(backups.runner.start(JobKind.CLEAN_UP, Optional.empty(), Optional.empty(), Optional.empty()));

        assertThat(vault.of(server)).extracting(Backup::reason).containsExactly(Reason.BEFORE_ARCHIVING, Reason.PLAYED);
        assertThat(vault.of(server).get(1).name()).contains("The castle is finished");
    }

    @Test
    void aDeletedServerLeavesNothingBehind() {
        ServerId server = ground.onlineServer("26.4.1");
        end(backups.runner.start(JobKind.BACK_UP, Optional.of(server), Optional.empty(), Optional.empty()));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> archive.delete(ground.robin, server));

        archive.delete(ground.alex, server);

        await(() -> ground.activities.whats().contains(What.SERVER_DELETED));
        assertThat(ground.fleet.all()).isEmpty();
        assertThat(ground.servers.all()).isEmpty();
        assertThat(ground.runtime.runs).isEmpty();
        assertThat(ground.folders.files(server)).isEmpty();
        assertThat(vault.of(server)).isEmpty();
        assertThat(archive.list(ground.alex)).isEmpty();
        assertThat(ground.activities.last(What.SERVER_DELETED).serverName()).contains("One");
    }

    @Test
    void aServerInTheArchiveCanBeDeletedAsWell() {
        ServerId server = ground.stoppedServer("26.4.1");
        end(archive.archive(ground.alex, server));

        archive.delete(ground.alex, server);

        await(() -> archive.list(ground.alex).isEmpty());
        assertThat(vault.of(server)).isEmpty();
        assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> archive.bringBack(ground.alex, server, true));
    }

    /** For example what somebody has chosen for a server that has never started. */
    @Test
    void whatWasPlannedForTheNextStartComesBackAsWell() {
        ServerId server = ground.onlineServer("26.4.1");
        ground.stop(server);
        ground.folders.write(server, ".chunkyard/import.zip", "everything from somewhere else");
        end(backups.runner.start(JobKind.BACK_UP, Optional.of(server), Optional.empty(), Optional.empty()));
        ground.runtime.now = ground.runtime.now.plusSeconds(1);

        end(archive.archive(ground.alex, server));
        assertThat(ground.folders.files(server)).isEmpty();
        end(archive.bringBack(ground.alex, server, false));

        assertThat(ground.folders.read(server, ".chunkyard/import.zip")).contains("everything from somewhere else");
    }

    /** Then the last backup would only take away what people have built since. */
    @Test
    void aServerWhoseFolderIsStillThereGoesOnWithThat() throws Exception {
        ServerId server = ground.onlineServer("1.17.1");
        ground.folders.write(server, "world/region/r.0.0.mca", "a castle");
        end(backups.runner.start(JobKind.BACK_UP, Optional.of(server), Optional.empty(), Optional.empty()));
        ground.stop(server);
        try (Playground other = new Playground()) {
            BackupVault same = new BackupVault(storage, other.folders);
            BackupTestVault jobs = new BackupTestVault(other, same, new WorldShelf(other.folders, other.properties),
                    ZoneOffset.UTC);
            ManageArchive found = archiveOf(other, same, jobs);
            other.folders.write(server, "world/region/r.0.0.mca", "a castle with a garden");
            other.folders.write(server, "chunkyard-software.properties", "minecraft=26.4.1");

            Job job = found.bringBack(other.alex, server, true).job();
            await(() -> jobs.jobs.unfinished().stream().noneMatch(one -> one.id().equals(job.id())));

            assertThat(other.folders.read(server, "world/region/r.0.0.mca")).contains("a castle with a garden");
            assertThat(other.fleet.now(server).server().version()).isEqualTo("26.4.1");
        }
    }

    /** All that Chunkyard has left are the backups, as after a broken disk with the database on it. */
    @Test
    void aServerIsFoundInTheBackups() throws Exception {
        ServerId server = ground.newServer(ServerKind.FABRIC, "26.4.1");
        ground.getOnline(server);
        ground.folders.write(server, "world/region/r.0.0.mca", "a castle");
        end(backups.runner.start(JobKind.BACK_UP, Optional.of(server), Optional.empty(), Optional.empty()));
        ground.stop(server);
        try (Playground other = new Playground()) {
            BackupVault same = new BackupVault(storage, other.folders);
            BackupTestVault jobs = new BackupTestVault(other, same, new WorldShelf(other.folders, other.properties),
                    ZoneOffset.UTC);
            ManageArchive found = archiveOf(other, same, jobs);

            assertThat(found.list(other.alex)).singleElement().satisfies(archived -> {
                assertThat(archived.found()).isTrue();
                assertThat(archived.server().name()).isEqualTo("One");
                assertThat(archived.server().kind()).isEqualTo(ServerKind.FABRIC);
            });
            ByteArrayOutputStream zip = new ByteArrayOutputStream();
            found.download(other.alex, server, zip);
            assertThat(zip.size()).isPositive();
            assertRefused(ErrorCode.LICENCE_NOT_ACCEPTED, () -> found.bringBack(other.alex, server, false));

            Job job = found.bringBack(other.alex, server, true).job();
            await(() -> jobs.jobs.unfinished().stream().noneMatch(one -> one.id().equals(job.id())));

            assertThat(other.state(server)).isEqualTo(ServerState.OFF);
            assertThat(other.folders.read(server, "world/region/r.0.0.mca")).contains("a castle");
            assertThat(found.list(other.alex)).isEmpty();
        }
    }

    private static ManageArchive archiveOf(Playground ground, BackupVault vault, BackupTestVault jobs) {
        new ArchiveWork(ground.fleet, ground.servers, ground.runtime, ground.folders, ground.programs, vault, jobs.net,
                ground.access, ground.diary, () -> ground.runtime.now).teach(jobs.runner);
        return new ManageArchive(ground.fleet, ground.servers, ground.folders, vault, jobs.runner, () -> ground.runtime.now);
    }

    private List<ServerId> watchForGone() {
        List<ServerId> gone = new CopyOnWriteArrayList<>();
        new ViewServers(ground.fleet, ground.access).watch(ground.alex, Optional.empty(), new ServerWatcher() {
            @Override
            public void changed(ServerNow now) {
            }

            @Override
            public void gone(ServerId server) {
                gone.add(server);
            }

            @Override
            public void console(List<LogLine> lines) {
            }

            @Override
            public void line(LogLine line) {
            }
        });
        return gone;
    }

    private JobEnd end(JobNow job) {
        await(() -> backups.jobs.unfinished().stream().noneMatch(one -> one.id().equals(job.job().id()))
                && backups.runner.running().isEmpty());
        return backups.jobs.ended(100).stream().filter(one -> one.id().equals(job.job().id())).findFirst().orElseThrow()
                .end().orElseThrow();
    }
}
