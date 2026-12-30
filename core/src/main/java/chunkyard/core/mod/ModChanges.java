package chunkyard.core.mod;

import java.io.InputStream;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.backup.Backup.Reason;
import chunkyard.core.backup.BackupId;
import chunkyard.core.backup.SafetyNet;
import chunkyard.core.mod.ModShelf.Trial;
import chunkyard.core.mod.ModpackRepair.Cure;
import chunkyard.core.server.Exchange;
import chunkyard.core.server.LogLine;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.ServerStatus.Step;
import chunkyard.core.server.StartChanges;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerFolders.ServerFile;
import chunkyard.core.setting.SettingMove;
import chunkyard.core.world.WorldShelf;

/**
 * Changes the mods of a server when it starts, or its version of Minecraft or of its modpack together with them, and brings
 * back everything as it was if it does not get through that start. The world goes back as well, because it may already have
 * changed.
 *
 * <p>As long as nobody could join, there is a note about the trial in the server's folder. So whatever happens to
 * Chunkyard or the computer in the middle, the next start begins with taking back what may only be half done.
 */
public final class ModChanges implements StartChanges {

    private static final Logger LOG = System.getLogger(ModChanges.class.getName());

    /** Whoever puts more than that into a modpack for servers has probably never tried it on one. */
    private static final int MOST_CURES = 15;

    private final ModShelf shelf;
    private final ModCatalogs catalog;
    private final ServerPrograms programs;
    private final ServerFolders folders;
    private final SafetyNet net;
    private final WorldShelf worlds;
    private final SettingMove settings;
    private final InstantSource clock;
    /** Not written down, so that no server gets another version long after somebody asked for it. */
    private final Map<ServerId, Upgrade> upgrades = new ConcurrentHashMap<>();
    private final ModpackInstaller installer;
    private final Diary diary;
    private final ModpackRepair repair;
    private final ModFetch fetch;
    /** How often a server was helped through the start that it is trying right now. */
    private final Map<ServerId, Integer> cured = new ConcurrentHashMap<>();
    private final Map<ServerId, Cure> cures = new ConcurrentHashMap<>();

    public ModChanges(ModShelf shelf, ModCatalogs catalog, ServerPrograms programs, ServerFolders folders, SafetyNet net,
            WorldShelf worlds, SettingMove settings, ModpackInstaller installer, Diary diary, InstantSource clock) {
        this.shelf = shelf;
        this.catalog = catalog;
        this.programs = programs;
        this.folders = folders;
        this.net = net;
        this.worlds = worlds;
        this.settings = settings;
        this.installer = installer;
        this.diary = diary;
        this.repair = new ModpackRepair(shelf, catalog, folders, clock);
        this.fetch = new ModFetch(shelf, catalog);
        this.clock = clock;
    }

    /**
     * Another version of Minecraft or of its modpack for the next start.
     *
     * @return false if somebody else already wants one
     */
    public boolean want(Upgrade upgrade) {
        return upgrades.putIfAbsent(upgrade.next().id(), upgrade) == null;
    }

    /** The server does not start for it after all. */
    public void leave(Upgrade upgrade) {
        upgrades.remove(upgrade.next().id(), upgrade);
    }

    /** Whether nobody could join since the last changes, so that they may still be taken back. */
    public boolean isTrying(ServerId server) {
        return shelf.trial(server).isPresent();
    }

    @Override
    public Server make(Server server, Progress progress) {
        Optional<ModpackWish> wish = shelf.wish(server.id());
        if (wish.isPresent()) {
            return firstModpack(server, wish.get(), progress);
        }
        Optional<Upgrade> upgrade = Optional.ofNullable(upgrades.remove(server.id()));
        Optional<Trial> trial = shelf.trial(server.id());
        boolean goesOn = trial.flatMap(Trial::modpack).isPresent()
                && (cured.containsKey(server.id()) || trial.flatMap(Trial::backup).isEmpty());
        if (goesOn) {
            return server;
        }
        Server now = server;
        if (trial.isPresent()) {
            now = goBack(server, false, progress);
            upgrade = upgradeAgain(now, trial.get());
        }
        if (upgrade.isPresent()) {
            return upgrade.get().modpack().isPresent()
                    ? updateModpack(now, upgrade.get(), upgrade.get().modpack().get(), progress)
                    : upgrade(now, upgrade.get(), progress);
        }
        Changes changes = shelf.changes(server.id());
        if (!changes.isEmpty() && !changes.stopped()) {
            changeMods(now, changes, progress);
        }
        return now;
    }

    /** Without its modpack, the server would be something else than what somebody wanted, so it does not start then. */
    private Server firstModpack(Server server, ModpackWish wish, Progress progress) {
        ModpackMove move = installer.prepare(server, wish, progress.with(Step.What.MODPACK));
        carryOut(server, move.next(), move.changes(), Optional.of(move), progress);
        shelf.forgetWish(server.id());
        return move.next();
    }

    private Server updateModpack(Server server, Upgrade upgrade, ModpackRelease release, Progress progress) {
        try {
            ModpackMove move = installer.prepare(server, release, progress.with(Step.What.MODPACK));
            carryOut(server, move.next(), move.changes().by(upgrade.by()), Optional.of(move), progress);
            return move.next();
        } catch (ChunkyardException e) {
            LOG.log(Level.WARNING, "The server " + server.name() + " keeps the version of its modpack", e);
            Server now = endTrialAfter(e, server, progress);
            shelf.setBackModpack(server.id(), new UpgradeSetback(release.number(), new Setback(e.code(), false, List.of())));
            return now;
        }
    }

    /** What could not be carried out at all leaves the server as it was, unless it stopped halfway. */
    private Server endTrialAfter(ChunkyardException problem, Server server, Progress progress) {
        if (shelf.trial(server.id()).isEmpty()) {
            return server;
        }
        if (problem.code() == ErrorCode.STOPPED_HALFWAY) {
            return goBack(server, false, progress);
        }
        shelf.endTrial(server.id(), true, false);
        return server;
    }

    /** The server was ended before anybody could join, so nobody knows yet whether it would have worked. */
    private Optional<Upgrade> upgradeAgain(Server server, Trial trial) {
        try {
            return trial.version().filter(programs.newerThan(server)::contains)
                    .map(version -> new Upgrade(server.onVersion(version, programs.java(version)),
                            new ModMove(List.of(), trial.changes()), trial.changes().by().orElse("")));
        } catch (ChunkyardException e) {
            LOG.log(Level.WARNING, "The server " + server.name() + " keeps its version of Minecraft for now", e);
            shelf.setBack(server.id(), new UpgradeSetback(trial.version().orElse(""),
                    new Setback(e.code(), false, List.of())));
            return Optional.empty();
        }
    }

    private Server upgrade(Server server, Upgrade upgrade, Progress progress) {
        try {
            carryOut(server, upgrade.next(), upgrade.mods().changes().by(upgrade.by()), Optional.empty(), progress);
            return upgrade.next();
        } catch (ChunkyardException e) {
            LOG.log(Level.WARNING, "The server " + server.name() + " keeps its version of Minecraft", e);
            Server now = endTrialAfter(e, server, progress);
            shelf.setBack(server.id(),
                    new UpgradeSetback(upgrade.next().version(), new Setback(e.code(), false, List.of())));
            return now;
        }
    }

    private void changeMods(Server server, Changes changes, Progress progress) {
        try {
            carryOut(server, server, changes, Optional.empty(), progress);
        } catch (ChunkyardException e) {
            LOG.log(Level.WARNING, "The server " + server.name() + " starts without the changes to its mods", e);
            endTrialAfter(e, server, progress);
            shelf.setBack(server.id(), new Setback(e.code(), false, List.of()));
        }
    }

    /**
     * @param next    the server as it is afterwards, which can have another version of Minecraft
     * @param modpack what else changes, if it gets a modpack or another version of it
     */
    private void carryOut(Server server, Server next, Changes wanted, Optional<ModpackMove> modpack, Progress progress) {
        Changes changes = fetch.fetch(next, shelf.installed(server), wanted);
        Optional<String> version = Optional.of(next.version()).filter(other -> !other.equals(server.version()));
        // A server without a world has nothing to lose, and nothing to go back to either.
        Optional<BackupId> backup = worlds.hasBeenPlayed(server.id())
                ? Optional.of(net.saveBefore(server,
                        modpack.isPresent() ? Reason.BEFORE_MODPACK_UPDATE
                                : version.isPresent() ? Reason.BEFORE_UPGRADE : Reason.BEFORE_CHANGING_MODS,
                        changes.by(),
                        progress.with(Step.What.BACK_UP, version)::accept))
                : Optional.empty();
        List<Mod> installed = shelf.installed(server);
        Exchange exchange = new Exchange();
        changes.wishes().forEach((file, wish) -> {
            Optional<Mod> now = installed.stream().filter(mod -> mod.file().equals(file)).findFirst();
            now.ifPresent(mod -> exchange.remove(ModShelf.pathOf(server, mod)));
            wish.ifPresent(mod -> exchange.put(ModShelf.pathOf(server, mod), mod.sha1(), mod.size(),
                    modpack.map(ModpackMove::jars).map(jars -> jars.get(mod.file()))
                            .orElse(() -> content(server, now, mod))));
        });
        modpack.ifPresent(move -> {
            move.files().forEach((path, file) -> exchange.put(path, file.checksum(), file.size(), file.source()));
            move.gone().forEach(exchange::remove);
        });
        Runnable noteBuild = modpack.isPresent()
                ? programs.bringTo(next, modpack.get().build(), modpack.get().pack().number(), exchange)
                : version.isPresent() ? programs.bringUpToDate(next, exchange)
                : changes.software() ? bringUpToDate(server, exchange) : () -> {
                };
        cured.remove(server.id());
        shelf.startTrial(server.id(), changes, backup, version, modpack.map(move -> move.pack().number()));
        exchange.carryOut(folders, server.id(), clock, progress.with(Step.What.CHANGE, version));
        noteBuild.run();
        version.ifPresent(other -> settings.carryOver(server, other));
        modpack.ifPresent(move -> {
            settings.adopt(next, move.settings());
            shelf.install(next.id(), move.pack());
            shelf.forgetBrought(next.id());
            installer.tidyUp(next.id());
        });
        if (next.kind().extras().isPresent()) {
            noteMods(next, changes.madeTo(installed));
            shelf.installed(next);
        }
    }

    /** What is in the folder now, with the time when it was written there. */
    private void noteMods(Server server, List<Mod> mods) {
        Map<String, Instant> written = folders.files(server.id()).stream()
                .collect(Collectors.toMap(ServerFile::path, ServerFile::modified));
        shelf.install(server.id(), mods.stream()
                // What a modpack brings and nobody knows says itself what it is, now that it is here.
                .filter(mod -> !mod.packed() || mod.release().isPresent())
                .map(mod -> mod.modified(written.getOrDefault(ModShelf.pathOf(server, mod), mod.modified())))
                .toList());
    }

    private InputStream content(Server server, Optional<Mod> now, Mod wish) {
        // What is there already only gets another name, for example when it is turned off.
        return now.filter(mod -> mod.sha1().equals(wish.sha1()))
                .flatMap(mod -> folders.open(server.id(), ModShelf.pathOf(server, mod)))
                .or(() -> shelf.uploaded(server.id(), wish))
                .orElseGet(() -> catalog.download(wish.release()
                        .orElseThrow(() -> new ChunkyardException(ErrorCode.DOWNLOAD_FAILED)).jar()));
    }

    /** Most mods do not need the newest software, so they do not have to wait for it either. */
    private Runnable bringUpToDate(Server server, Exchange exchange) {
        try {
            if (programs.newerBuild(server).isPresent()) {
                return programs.bringUpToDate(server, exchange);
            }
        } catch (ChunkyardException e) {
            LOG.log(Level.WARNING, "The server " + server.name() + " keeps its software for now", e);
        }
        return () -> {
        };
    }

    @Override
    public void worked(Server server) {
        ServerId id = server.id();
        Optional<Trial> trial = shelf.trial(id);
        if (trial.isPresent()) {
            shelf.endTrial(id, false, false);
            shelf.forgetSetback(id);
            cured.remove(id);
            trial.get().modpack().ifPresent(_ -> shelf.forgetModpackSetback(id));
            trial.get().version().ifPresent(_ -> shelf.forgetUpgradeSetback(id));
        } else if (shelf.changes(id).isEmpty()) {
            shelf.forgetSetback(id);
        }
    }

    @Override
    public boolean failed(Server server, List<LogLine> log) {
        Optional<Trial> trial = shelf.trial(server.id());
        Optional<String> modpack = trial.flatMap(Trial::modpack);
        if (modpack.isPresent() && canBeCured(server, log)) {
            return true;
        }
        cured.remove(server.id());
        Optional<String> version = trial.flatMap(Trial::version);
        boolean canGoBack = trial.flatMap(Trial::backup).isPresent();
        List<String> reasons = new StartFailure(log).reasons();
        if (canGoBack && (modpack.isPresent() || version.isPresent())) {
            Setback setback = new Setback(reasons.isEmpty() ? ErrorCode.SERVER_CRASHED : ErrorCode.MODS_KEEP_IT_DOWN, true,
                    reasons);
            modpack.ifPresentOrElse(number -> shelf.setBackModpack(server.id(), new UpgradeSetback(number, setback)),
                    () -> shelf.setBack(server.id(), new UpgradeSetback(version.get(), setback)));
        } else if (canGoBack || !reasons.isEmpty()) {
            shelf.setBack(server.id(), new Setback(ErrorCode.MODS_KEEP_IT_DOWN, canGoBack, reasons));
        }
        if (trial.isPresent() && !canGoBack) {
            // Whoever set the server up goes on from here, and does not have to choose everything again.
            shelf.endTrial(server.id(), false, false);
        }
        return canGoBack;
    }

    private boolean canBeCured(Server server, List<LogLine> log) {
        int before = cured.getOrDefault(server.id(), 0);
        if (before >= MOST_CURES) {
            return false;
        }
        Optional<Cure> cure = repair.find(server, log);
        cure.ifPresent(found -> {
            cured.put(server.id(), before + 1);
            cures.put(server.id(), found);
        });
        return cure.isPresent();
    }

    @Override
    public Server takeBack(Server server, Progress progress) {
        Cure cure = cures.remove(server.id());
        if (cure != null) {
            repair.carryOut(server, cure, progress.with(Step.What.LEAVE_OUT));
            return server;
        }
        Server then = goBack(server, true, progress);
        diary.note(clock.instant(), Optional.empty(), Optional.of(then), What.CHANGE_TAKEN_BACK, "", "", "");
        return then;
    }

    /** @param stop whether somebody has to say so before all of it is tried again */
    private Server goBack(Server server, boolean stop, Progress progress) {
        try {
            Optional<BackupId> backup = shelf.trial(server.id()).flatMap(Trial::backup);
            Server then = backup.isEmpty() ? server
                    : net.goBackTo(server, backup.get(), progress.with(Step.What.TAKE_BACK)::accept);
            shelf.endTrial(server.id(), true, stop);
            return then;
        } catch (ChunkyardException e) {
            if (e.code() != ErrorCode.BACKUP_NOT_FOUND && e.code() != ErrorCode.BACKUP_DAMAGED) {
                throw e;
            }
            // Somebody has deleted it meanwhile, or the disk is broken. The next try would not find it either.
            LOG.log(Level.ERROR, "The server " + server.name() + " cannot get back what it had before its last change", e);
            shelf.endTrial(server.id(), false, false);
            shelf.setBack(server.id(), new Setback(e.code(), false, List.of()));
            return server;
        }
    }

    @Override
    public void forget(ServerId server) {
        shelf.forget(server);
    }
}
