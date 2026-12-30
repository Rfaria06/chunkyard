package chunkyard.core.upgrade;

import java.time.Duration;
import java.time.InstantSource;
import java.util.List;
import java.util.Optional;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.backup.Backup;
import chunkyard.core.backup.SafetyNet;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobNow;
import chunkyard.core.job.JobRunner;
import chunkyard.core.mod.ModChanges;
import chunkyard.core.mod.ModMove;
import chunkyard.core.mod.ModMover;
import chunkyard.core.mod.ModShelf;
import chunkyard.core.mod.Upgrade;
import chunkyard.core.server.FriendVersions;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.upgrade.Upgrades.Done;

/**
 * Moves a server to a newer version of Minecraft, together with its mods and its Java. {@link ModChanges} does that when
 * the server starts, and takes all of it back if nobody can join afterwards.
 */
@UseCase
public final class ManageUpgrades {

    private final ServerFleet fleet;
    private final ServerPrograms programs;
    private final UpgradeScout scout;
    private final ModMover mover;
    private final ModShelf shelf;
    private final ModChanges changes;
    private final SafetyNet net;
    private final JobRunner runner;
    private final FriendVersions friends;
    private final Diary diary;
    private final InstantSource clock;

    public ManageUpgrades(ServerFleet fleet, ServerPrograms programs, UpgradeScout scout, ModMover mover, ModShelf shelf,
            ModChanges changes, SafetyNet net, JobRunner runner, FriendVersions friends, Diary diary,
            InstantSource clock) {
        this.fleet = fleet;
        this.programs = programs;
        this.scout = scout;
        this.mover = mover;
        this.shelf = shelf;
        this.changes = changes;
        this.net = net;
        this.runner = runner;
        this.friends = friends;
        this.diary = diary;
        this.clock = clock;
    }

    public Upgrades list(Actor actor, ServerId id) {
        actor.requireHelper(id);
        ServerNow now = fleet.now(id);
        Server server = now.server();
        List<String> newer = newerThan(server);
        Optional<NextVersion> next = scout.next(server, newer);
        return new Upgrades(friends.of(server), server.daring(), newer, next,
                next.filter(found -> scout.isWorthTelling(id, found.version())).isPresent(),
                net.beforeLastUpgrade(server).map(backup -> new Done(backup.then().version(), backup.at(), backup.madeBy(),
                        backup.id(), playedSince(backup, now))),
                shelf.upgradeSetback(id));
    }

    private Duration playedSince(Backup backup, ServerNow now) {
        Duration played = now.playedUntil(clock.instant()).minus(backup.then().played());
        return played.isNegative() ? Duration.ZERO : played;
    }

    /** Says what would happen, and changes nothing. */
    public UpgradeCheck check(Actor actor, ServerId id, String version) {
        actor.requireAdmin();
        Server server = requireNewer(fleet.now(id).server(), version);
        UpgradeCheck check = scout.check(server, version, mover.look(server, version));
        scout.remember(server, check);
        return check;
    }

    /**
     * Returns at once. Whoever is playing gets a warning, and the server is backed up before anything changes. It is
     * started for it if it was off.
     *
     * @param anyway whether to turn off the mods or plugins that cannot come along yet. Otherwise the server keeps its
     *               version if there are any
     */
    public ServerNow upgrade(Actor actor, ServerId id, String version, boolean anyway) {
        actor.requireAdmin();
        Server server = requireNewer(fleet.now(id).server(), version);
        if (changes.isTrying(id)) {
            throw new ChunkyardException(ErrorCode.UPGRADE_UNFINISHED);
        }
        ModMove mods = mover.look(server, version);
        UpgradeCheck check = scout.check(server, version, mods);
        if (!check.software() || !anyway && !check.isReady()) {
            throw new ChunkyardException(ErrorCode.UPGRADE_NOT_READY);
        }
        if (!check.hasRoom()) {
            throw new ChunkyardException(ErrorCode.DISK_FULL);
        }
        Upgrade upgrade = new Upgrade(server.onVersion(version, check.java()), mods, actor.name());
        if (!changes.want(upgrade)) {
            throw new ChunkyardException(ErrorCode.SERVER_BUSY);
        }
        // Before the server does anything, because it could already have the next one to tell about.
        shelf.forgetUpgradeSetback(id);
        try {
            ServerNow now = fleet.restartForVersion(id, version);
            diary.note(actor, server, What.UPGRADED, "", server.version(), version);
            return now;
        } catch (ChunkyardException e) {
            changes.leave(upgrade);
            throw e;
        }
    }

    /** A server with a modpack follows that, see {@link chunkyard.core.mod.ManageModpacks}. */
    private List<String> newerThan(Server server) {
        return shelf.hasModpack(server.id()) ? List.of() : programs.newerThan(server);
    }

    private Server requireNewer(Server server, String version) {
        if (!newerThan(server).contains(version)) {
            throw new ChunkyardException(ErrorCode.VERSION_UNKNOWN);
        }
        return server;
    }

    /** Returns at once. The server goes back to the moment right before the upgrade, and can come back from there. */
    public JobNow undo(Actor actor, ServerId id) {
        actor.requireAdmin();
        Backup backup = net.beforeLastUpgrade(fleet.now(id).server())
                .orElseThrow(() -> new ChunkyardException(ErrorCode.UPGRADE_NOT_FOUND));
        return runner.start(JobKind.GO_BACK, Optional.of(id), Optional.of(backup.id().value()), Optional.of(actor.name()));
    }

    /**
     * Chooses whether the server may also get versions that are not finished yet, and looks again for what it could get.
     *
     * @param daring whether to tell people about those as well
     */
    public Upgrades dare(Actor actor, ServerId id, boolean daring) {
        actor.requireAdmin();
        Server before = fleet.now(id).server();
        if (before.daring() != daring) {
            fleet.dare(id, daring);
            diary.note(actor, before, daring ? What.UNFINISHED_WANTED : What.UNFINISHED_UNWANTED);
            scout.forget(id);
        }
        return list(actor, id);
    }

    /**
     * Whoever does not want a version does not have to hear about it again and again. They still hear about the next one.
     *
     * @param wanted whether to tell people about this version
     */
    public Upgrades remind(Actor actor, ServerId id, String version, boolean wanted) {
        actor.requireAdmin();
        requireNewer(fleet.now(id).server(), version);
        scout.silence(id, wanted ? Optional.empty() : Optional.of(version));
        shelf.forgetUpgradeSetback(id);
        return list(actor, id);
    }
}
