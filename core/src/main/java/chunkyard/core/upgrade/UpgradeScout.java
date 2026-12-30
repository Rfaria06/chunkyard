package chunkyard.core.upgrade;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import chunkyard.core.ChunkyardException;
import chunkyard.core.backup.SafetyNet;
import chunkyard.core.mod.ModMove;
import chunkyard.core.mod.ModMover;
import chunkyard.core.server.PropertyFiles;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.port.ServerFolders;

/**
 * Finds out which version of Minecraft a server could get next. What it found is kept in the server's folder, because
 * that takes many questions to others. It checks no permissions, so it is only for the use cases.
 */
public final class UpgradeScout {

    private static final Logger LOG = System.getLogger(UpgradeScout.class.getName());

    private static final String NOTES = ".chunkyard/upgrade.properties";
    /** Each asks the catalog about all mods once more, and nobody wants to be far behind anyway. */
    private static final int MOST_VERSIONS = 5;
    /** For what a server writes in its first minutes with another version. */
    private static final long SPARE_ROOM = 500_000_000;

    private final ServerPrograms programs;
    private final ModMover mover;
    private final SafetyNet net;
    private final ServerFolders folders;
    private final PropertyFiles files;
    private final InstantSource clock;

    public UpgradeScout(ServerPrograms programs, ModMover mover, SafetyNet net, ServerFolders folders, InstantSource clock) {
        this.programs = programs;
        this.mover = mover;
        this.net = net;
        this.folders = folders;
        this.files = new PropertyFiles(folders);
        this.clock = clock;
    }

    private UpgradeCheck check(Server server, String version) {
        return check(server, version, mover.look(server, version));
    }

    /** @param mods what would become of them */
    UpgradeCheck check(Server server, String version, ModMove mods) {
        boolean software = programs.canRun(server, version);
        Server next = server.onVersion(version, programs.java(version));
        long download = software ? programs.size(next) + mods.size() : 0;
        return new UpgradeCheck(version, next.java(), software, programs.isFinished(server.kind(), version), mods.mods(),
                folders.freeSpace(), download + net.roomFor(server) + SPARE_ROOM);
    }

    /**
     * Looks for the newest version that the server could get right now. If there is none, it is the newest one that only
     * waits for mods, and otherwise the newest of all.
     */
    Optional<NextVersion> look(Server server) {
        List<String> newer = programs.newerThan(server);
        Optional<UpgradeCheck> best = Optional.empty();
        List<String> possible = newer.stream().filter(version -> programs.canRun(server, version))
                .limit(MOST_VERSIONS).toList();
        for (String version : possible) {
            UpgradeCheck check = check(server, version);
            if (best.isEmpty() || check.isReady()) {
                best = Optional.of(check);
            }
            if (check.isReady()) {
                break;
            }
        }
        Optional<NextVersion> next = best.or(() -> newer.stream().findFirst().map(version -> check(server, version)))
                .map(check -> NextVersion.of(check, clock.instant()));
        note(server, next);
        return next;
    }

    /** Something may have become ready since Chunkyard looked for the last time. */
    void remember(Server server, UpgradeCheck check) {
        if (known(server).filter(next -> next.version().equals(check.version())).isPresent()) {
            note(server, Optional.of(NextVersion.of(check, clock.instant())));
        }
    }

    /**
     * What was found the last time, or what can be found now if nothing is known yet.
     *
     * @param newer every version that is newer than the server's
     */
    Optional<NextVersion> next(Server server, List<String> newer) {
        Optional<NextVersion> known = known(server).filter(next -> newer.contains(next.version()));
        if (known.isPresent() || newer.isEmpty()) {
            return known;
        }
        try {
            return look(server);
        } catch (ChunkyardException e) {
            LOG.log(Level.WARNING, "Could not find out which version " + server.name() + " could get next", e);
            return Optional.empty();
        }
    }

    /** What was found the last time, as far as it is about the version that the server has now. */
    Optional<NextVersion> known(Server server) {
        Properties notes = files.read(server.id(), NOTES);
        return server.version().equals(notes.getProperty("for")) && notes.containsKey("version")
                ? Optional.of(new NextVersion(notes.getProperty("version"),
                        Boolean.parseBoolean(notes.getProperty("software")), Integer.parseInt(notes.getProperty("missing")),
                        Instant.parse(notes.getProperty("looked-at"))))
                : Optional.empty();
    }

    private synchronized void note(Server server, Optional<NextVersion> next) {
        Properties notes = new Properties();
        notes.setProperty("for", server.version());
        next.ifPresent(found -> {
            notes.setProperty("version", found.version());
            notes.setProperty("software", String.valueOf(found.software()));
            notes.setProperty("missing", String.valueOf(found.missing()));
            notes.setProperty("looked-at", found.lookedAt().toString());
        });
        silenced(server.id()).ifPresent(version -> notes.setProperty("silenced", version));
        files.write(server.id(), NOTES, notes);
    }

    /** What was found counts no longer, because the server can get other versions now. */
    synchronized void forget(ServerId server) {
        folders.delete(server, NOTES);
    }

    /** Whether people should hear about this version. */
    boolean isWorthTelling(ServerId server, String version) {
        return !silenced(server).equals(Optional.of(version));
    }

    private Optional<String> silenced(ServerId server) {
        return Optional.ofNullable(files.read(server, NOTES).getProperty("silenced"));
    }

    /** @param version nobody has to hear about it anymore. Empty if they should hear about everything */
    synchronized void silence(ServerId server, Optional<String> version) {
        Properties notes = files.read(server, NOTES);
        notes.remove("silenced");
        version.ifPresent(name -> notes.setProperty("silenced", name));
        files.write(server, NOTES, notes);
    }
}
