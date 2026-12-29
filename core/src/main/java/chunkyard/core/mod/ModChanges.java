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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.backup.Backup.Reason;
import chunkyard.core.backup.BackupId;
import chunkyard.core.backup.SafetyNet;
import chunkyard.core.mod.ModShelf.Trial;
import chunkyard.core.mod.port.ModCatalog;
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
 * Changes the mods of a server when it starts, or its version of Minecraft together with them, and brings back everything
 * as it was if it does not get through that start. The world goes back as well, because it may already have changed.
 *
 * <p>As long as nobody could join, there is a note about the trial in the server's folder. So whatever happens to
 * Chunkyard or the computer in the middle, the next start begins with taking back what may only be half done.
 */
public final class ModChanges implements StartChanges {

    private static final Logger LOG = System.getLogger(ModChanges.class.getName());

    /** Fabric explains what is wrong in sentences for people. Before them, it lists what it would try. */
    private static final String EXPLANATION = "More details:";
    private static final Pattern REASON = Pattern.compile("\\s+- (.+)");
    private static final Pattern BROKEN = Pattern.compile(".*(Could not execute entrypoint stage .*, provided by '.+').*");
    private static final int MOST_REASONS = 10;

    private final ModShelf shelf;
    private final ModCatalog catalog;
    private final ServerPrograms programs;
    private final ServerFolders folders;
    private final SafetyNet net;
    private final WorldShelf worlds;
    private final SettingMove settings;
    private final InstantSource clock;
    /** Not written down, so that no server gets another version long after somebody asked for it. */
    private final Map<ServerId, Upgrade> upgrades = new ConcurrentHashMap<>();

    public ModChanges(ModShelf shelf, ModCatalog catalog, ServerPrograms programs, ServerFolders folders, SafetyNet net,
            WorldShelf worlds, SettingMove settings, InstantSource clock) {
        this.shelf = shelf;
        this.catalog = catalog;
        this.programs = programs;
        this.folders = folders;
        this.net = net;
        this.worlds = worlds;
        this.settings = settings;
        this.clock = clock;
    }

    /**
     * Another version of Minecraft for the next start.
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
        Optional<Upgrade> upgrade = Optional.ofNullable(upgrades.remove(server.id()));
        Optional<Trial> trial = shelf.trial(server.id());
        Server now = server;
        if (trial.isPresent()) {
            now = goBack(server, false, progress);
            upgrade = upgradeAgain(now, trial.get());
        }
        if (upgrade.isPresent()) {
            return upgrade(now, upgrade.get(), progress);
        }
        Changes changes = shelf.changes(server.id());
        if (!changes.isEmpty() && !changes.stopped()) {
            changeMods(now, changes, progress);
        }
        return now;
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
            carryOut(server, upgrade.next(), upgrade.mods().changes().by(upgrade.by()), progress);
            return upgrade.next();
        } catch (ChunkyardException e) {
            LOG.log(Level.WARNING, "The server " + server.name() + " keeps its version of Minecraft", e);
            Server now = server;
            if (shelf.trial(server.id()).isPresent()) {
                if (e.code() == ErrorCode.STOPPED_HALFWAY) {
                    now = goBack(server, false, progress);
                } else {
                    shelf.endTrial(server.id(), true, false);
                }
            }
            shelf.setBack(server.id(),
                    new UpgradeSetback(upgrade.next().version(), new Setback(e.code(), false, List.of())));
            return now;
        }
    }

    private void changeMods(Server server, Changes changes, Progress progress) {
        try {
            carryOut(server, server, changes, progress);
        } catch (ChunkyardException e) {
            LOG.log(Level.WARNING, "The server " + server.name() + " starts without the changes to its mods", e);
            if (shelf.trial(server.id()).isPresent()) {
                if (e.code() == ErrorCode.STOPPED_HALFWAY) {
                    goBack(server, false, progress);
                } else {
                    shelf.endTrial(server.id(), true, false);
                }
            }
            shelf.setBack(server.id(), new Setback(e.code(), false, List.of()));
        }
    }

    /** @param next the server as it is afterwards, which can have another version of Minecraft */
    private void carryOut(Server server, Server next, Changes changes, Progress progress) {
        Optional<String> version = Optional.of(next.version()).filter(other -> !other.equals(server.version()));
        // A server without a world has nothing to lose, and nothing to go back to either.
        Optional<BackupId> backup = worlds.hasBeenPlayed(server.id())
                ? Optional.of(net.saveBefore(server,
                        version.isPresent() ? Reason.BEFORE_UPGRADE : Reason.BEFORE_CHANGING_MODS, changes.by(),
                        progress.with(Step.What.BACK_UP, version)::accept))
                : Optional.empty();
        List<Mod> installed = shelf.installed(server);
        Exchange exchange = new Exchange();
        changes.wishes().forEach((file, wish) -> {
            Optional<Mod> now = installed.stream().filter(mod -> mod.file().equals(file)).findFirst();
            now.ifPresent(mod -> exchange.remove(ModShelf.pathOf(server, mod)));
            wish.ifPresent(mod -> exchange.put(ModShelf.pathOf(server, mod), mod.sha1(), mod.size(),
                    () -> content(server, now, mod)));
        });
        Runnable noteBuild = version.isPresent() ? programs.bringUpToDate(next, exchange)
                : changes.software() ? bringUpToDate(server, exchange) : () -> {
                };
        shelf.startTrial(server.id(), changes, backup, version);
        exchange.carryOut(folders, server.id(), clock, progress.with(Step.What.CHANGE, version));
        noteBuild.run();
        version.ifPresent(other -> settings.carryOver(server, other));
        if (server.kind().extras().isPresent()) {
            noteMods(server, changes.madeTo(installed));
        }
    }

    /** What is in the folder now, with the time when it was written there. */
    private void noteMods(Server server, List<Mod> mods) {
        Map<String, Instant> written = folders.files(server.id()).stream()
                .collect(Collectors.toMap(ServerFile::path, ServerFile::modified));
        shelf.install(server.id(), mods.stream()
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
            trial.get().version().ifPresent(_ -> shelf.forgetUpgradeSetback(id));
        } else if (shelf.changes(id).isEmpty()) {
            shelf.forgetSetback(id);
        }
    }

    @Override
    public boolean failed(Server server, List<LogLine> log) {
        Optional<Trial> trial = shelf.trial(server.id());
        Optional<String> version = trial.flatMap(Trial::version);
        boolean canGoBack = trial.flatMap(Trial::backup).isPresent();
        List<String> reasons = reasonsIn(log);
        if (canGoBack && version.isPresent()) {
            ErrorCode problem = reasons.isEmpty() ? ErrorCode.SERVER_CRASHED : ErrorCode.MODS_KEEP_IT_DOWN;
            shelf.setBack(server.id(), new UpgradeSetback(version.get(), new Setback(problem, true, reasons)));
        } else if (canGoBack || !reasons.isEmpty()) {
            shelf.setBack(server.id(), new Setback(ErrorCode.MODS_KEEP_IT_DOWN, canGoBack, reasons));
        }
        if (trial.isPresent() && !canGoBack) {
            // Whoever set the server up goes on from here, and does not have to choose everything again.
            shelf.endTrial(server.id(), false, false);
        }
        return canGoBack;
    }

    static List<String> reasonsIn(List<LogLine> log) {
        List<String> lines = log.stream().map(LogLine::text).toList();
        int start = lines.lastIndexOf(EXPLANATION);
        if (start >= 0) {
            return lines.stream().skip(start + 1L)
                    .map(REASON::matcher)
                    .takeWhile(Matcher::matches)
                    .map(reason -> reason.group(1))
                    .limit(MOST_REASONS)
                    .toList();
        }
        return lines.stream()
                .map(BROKEN::matcher)
                .filter(Matcher::matches)
                .map(broken -> broken.group(1))
                .distinct()
                .limit(MOST_REASONS)
                .toList();
    }

    @Override
    public Server takeBack(Server server, Progress progress) {
        return goBack(server, true, progress);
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
