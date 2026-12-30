package chunkyard.core.backup;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobNow;
import chunkyard.core.job.JobRunner;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;

@UseCase
public final class ManageBackups {

    private static final Pattern NAME = Pattern.compile("[^\\p{Cntrl}]{1,60}");

    private final ServerFleet fleet;
    private final BackupVault vault;
    private final JobRunner runner;
    private final BackupPlan plan;
    private final Diary diary;

    public ManageBackups(ServerFleet fleet, BackupVault vault, JobRunner runner, BackupPlan plan, Diary diary) {
        this.fleet = fleet;
        this.vault = vault;
        this.runner = runner;
        this.plan = plan;
        this.diary = diary;
    }

    /** Newest first. */
    public List<Backup> list(Actor actor, ServerId server) {
        actor.requireHelper(server);
        return vault.of(fleet.now(server).server().id());
    }

    public Backup one(Actor actor, ServerId server, BackupId backup) {
        actor.requireAdmin();
        return vault.get(server, backup);
    }

    /** Returns at once. The backup is there as soon as the job has ended. */
    public JobNow backUp(Actor actor, ServerId server) {
        actor.requireAdmin();
        return runner.start(JobKind.BACK_UP, Optional.of(fleet.now(server).server().id()), Optional.empty(),
                Optional.of(actor.name()));
    }

    /**
     * Returns at once. The server stops for it and starts again afterwards, and its current state is saved before, so
     * that it can come back the same way.
     */
    public JobNow goBack(Actor actor, ServerId server, BackupId backup) {
        actor.requireAdmin();
        if (vault.get(server, backup).damaged()) {
            throw new ChunkyardException(ErrorCode.BACKUP_DAMAGED);
        }
        return runner.start(JobKind.GO_BACK, Optional.of(fleet.now(server).server().id()), Optional.of(backup.value()),
                Optional.of(actor.name()));
    }

    /** A backup with a name is kept until somebody deletes it. Without one, it goes when its time has come. */
    public Backup rename(Actor actor, ServerId server, BackupId backup, Optional<String> name) {
        actor.requireAdmin();
        Optional<String> wish = name.map(String::strip).filter(wished -> !wished.isEmpty());
        if (wish.isPresent() && !NAME.matcher(wish.get()).matches()) {
            throw new ChunkyardException(ErrorCode.BACKUP_NAME_INVALID);
        }
        Backup renamed = vault.rename(server, backup, wish);
        diary.note(actor, fleet.now(server).server(), What.BACKUP_NAMED, renamed.at().toString(), "", wish.orElse(""));
        return renamed;
    }

    public void delete(Actor actor, ServerId server, BackupId backup) {
        actor.requireAdmin();
        Backup gone = vault.get(server, backup);
        vault.delete(server, backup);
        diary.note(actor, fleet.now(server).server(), What.BACKUP_DELETED, gone.at().toString());
    }

    /**
     * Writes the backup as a zip that can be used without Chunkyard.
     *
     * @throws IOException if nobody wants the rest of the zip, or if the backup turns out to be damaged. What was
     *                     written until then is not a complete zip
     */
    public void download(Actor actor, ServerId server, BackupId backup, OutputStream out) throws IOException {
        actor.requireAdmin();
        vault.zip(vault.get(server, backup), out);
    }

    public BackupSettings settings(Actor actor) {
        actor.requireHelper();
        return new BackupSettings(vault.place(), plan.hours(), BackupPlan.POSSIBLE_HOURS, plan.keeping());
    }

    public BackupSettings backUpEvery(Actor actor, int hours) {
        actor.requireAdmin();
        int before = plan.hours();
        plan.setHours(hours);
        diary.note(actor, What.BACKUP_HOURS_CHANGED, "", String.valueOf(before), String.valueOf(hours));
        return settings(actor);
    }

    /** Whatever is too much then goes with the next clean-up. */
    public BackupSettings keep(Actor actor, Keeping keeping) {
        actor.requireAdmin();
        Keeping before = plan.keeping();
        plan.setKeeping(keeping);
        diary.note(actor, What.BACKUP_KEEPING_CHANGED, "", before.name(), keeping.name());
        return settings(actor);
    }
}
