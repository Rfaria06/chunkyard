package chunkyard.core.mod;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.backup.BackupId;
import chunkyard.core.mod.port.JarReader;
import chunkyard.core.mod.port.JarReader.Label;
import chunkyard.core.mod.port.ModCatalog;
import chunkyard.core.server.CheckedDownload;
import chunkyard.core.server.PropertyFiles;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerFolders.ServerFile;

/**
 * The mods and plugins of every server. What is known about them is in a file next to them, so it goes back in time
 * together with them. What only matters until the next start is in Chunkyard's own corner of the folder, which no backup
 * holds. It checks no permissions, so it is only for the use cases.
 */
public final class ModShelf {

    private static final Logger LOG = System.getLogger(ModShelf.class.getName());

    /** At the end of the name of a file, it keeps every kind of server from loading it. */
    private static final String OFF = ".disabled";
    private static final String JAR = ".jar";

    private static final String INSTALLED = "chunkyard-mods.properties";
    private static final String OWN = ".chunkyard/";
    private static final String CHANGES = OWN + "mod-changes.properties";
    private static final String TRIAL = OWN + "mod-trial.properties";
    private static final String UPDATES = OWN + "mod-updates.properties";
    private static final String SETBACK = OWN + "mod-setback.properties";
    private static final String UPLOADS = OWN + "mods/";

    private final ServerFolders folders;
    private final PropertyFiles files;
    private final ModCatalog catalog;
    private final JarReader jars;

    public ModShelf(ServerFolders folders, ModCatalog catalog, JarReader jars) {
        this.folders = folders;
        this.files = new PropertyFiles(folders);
        this.catalog = catalog;
        this.jars = jars;
    }

    /** Everything that is in the folder, also what somebody put there or exchanged by hand. By name. */
    synchronized List<Mod> installed(Server server) {
        Map<String, Mod> known = read(server.id(), INSTALLED).values().stream().flatMap(Optional::stream)
                .collect(Collectors.toMap(Mod::file, mod -> mod));
        List<Mod> mods = new ArrayList<>();
        List<Mod> strangers = new ArrayList<>();
        for (ServerFile file : jarsOf(server)) {
            boolean on = !file.path().endsWith(OFF);
            String name = nameOf(file.path());
            Mod mod = known.get(name);
            if (mod != null && mod.size() == file.size() && mod.modified().equals(file.modified())) {
                mods.add(mod.on(on));
            } else {
                look(server, file, name, on, mod == null || mod.chosen()).ifPresent(strangers::add);
            }
        }
        mods.addAll(recognise(strangers));
        mods.sort(Comparator.comparing(Mod::name, String.CASE_INSENSITIVE_ORDER));
        if (!Set.copyOf(mods).equals(Set.copyOf(known.values()))) {
            install(server.id(), mods);
        }
        return mods;
    }

    /** Asks the catalog once more about the files it did not know. */
    synchronized void recogniseAgain(Server server) {
        List<Mod> mods = installed(server);
        List<Mod> recognised = new ArrayList<>(mods.stream().filter(mod -> mod.release().isPresent()).toList());
        recognised.addAll(recognise(mods.stream().filter(mod -> mod.release().isEmpty()).toList()));
        if (!Set.copyOf(recognised).equals(Set.copyOf(mods))) {
            install(server.id(), recognised);
        }
    }

    private List<ServerFile> jarsOf(Server server) {
        String folder = server.kind().extras().map(name -> name + "/").orElse(null);
        return folder == null ? List.of() : folders.files(server.id()).stream()
                .filter(file -> file.path().startsWith(folder) && file.path().indexOf('/', folder.length()) < 0)
                .filter(file -> file.path().endsWith(JAR) || file.path().endsWith(JAR + OFF))
                .toList();
    }

    private static String nameOf(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        return name.endsWith(OFF) ? name.substring(0, name.length() - OFF.length()) : name;
    }

    /** Empty if the file is gone by now. */
    private Optional<Mod> look(Server server, ServerFile file, String name, boolean on, boolean chosen) {
        Optional<String> sha1 = sha1(server.id(), file.path());
        if (sha1.isEmpty()) {
            return Optional.empty();
        }
        Label label = label(server, file.path())
                .orElseGet(() -> new Label(name.substring(0, name.length() - JAR.length()), "", Friends.CAN_ADD_IT));
        return Optional.of(new Mod(name, label.name(), label.number(), label.friends(), on, chosen, sha1.get(),
                file.size(), file.modified(), Optional.empty()));
    }

    private Optional<Label> label(Server server, String path) {
        Optional<InputStream> jar = folders.open(server.id(), path);
        if (jar.isEmpty()) {
            return Optional.empty();
        }
        try (InputStream in = jar.get()) {
            return jars.read(server.kind(), in);
        } catch (IOException e) {
            LOG.log(Level.WARNING, "The file " + path + " of the server " + server.name() + " cannot be read", e);
            return Optional.empty();
        }
    }

    private Optional<String> sha1(ServerId server, String path) {
        MessageDigest digest = CheckedDownload.digest("SHA-1");
        Optional<InputStream> file = folders.open(server, path);
        if (file.isEmpty()) {
            return Optional.empty();
        }
        try (InputStream in = new DigestInputStream(file.get(), digest)) {
            in.transferTo(OutputStream.nullOutputStream());
            return Optional.of(HexFormat.of().formatHex(digest.digest()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private List<Mod> recognise(List<Mod> strangers) {
        if (strangers.isEmpty()) {
            return List.of();
        }
        Map<String, Release> found;
        try {
            found = catalog.recognise(strangers.stream().map(Mod::sha1).toList());
        } catch (ChunkyardException e) {
            // They are still there, even if nobody knows yet what they are.
            LOG.log(Level.WARNING, "Could not find out which mods some files are", e);
            return strangers;
        }
        return strangers.stream()
                .map(mod -> Optional.ofNullable(found.get(mod.sha1())).map(mod::known).orElse(mod))
                .toList();
    }

    /** Notes what is in the folder. */
    synchronized void install(ServerId server, Collection<Mod> mods) {
        Map<String, Optional<Mod>> all = new LinkedHashMap<>();
        mods.forEach(mod -> all.put(mod.file(), Optional.of(mod)));
        files.write(server, INSTALLED, write(all));
    }

    /** Where a mod is in the server's folder. */
    static String pathOf(Server server, Mod mod) {
        return server.kind().extras().orElseThrow() + "/" + mod.file() + (mod.on() ? "" : OFF);
    }

    synchronized Changes changes(ServerId server) {
        return changes(server, CHANGES);
    }

    private Changes changes(ServerId server, String path) {
        Properties notes = files.read(server, path);
        return new Changes(read(notes), Boolean.parseBoolean(notes.getProperty("software")),
                Optional.ofNullable(notes.getProperty("by")), Boolean.parseBoolean(notes.getProperty("stopped")));
    }

    synchronized void wait(ServerId server, Changes changes) {
        if (changes.isEmpty()) {
            folders.delete(server, CHANGES);
        } else {
            files.write(server, CHANGES, write(changes));
        }
        clearUploads(server, changes);
    }

    private static Properties write(Changes changes) {
        Properties notes = write(changes.wishes());
        notes.setProperty("software", String.valueOf(changes.software()));
        notes.setProperty("stopped", String.valueOf(changes.stopped()));
        changes.by().ifPresent(name -> notes.setProperty("by", name));
        return notes;
    }

    /**
     * What waited is being made now, and from here on somebody can want something else for the time after that.
     *
     * @param backup holds everything as it was before. Empty if there was nothing to lose
     */
    synchronized void startTrial(ServerId server, Changes changes, Optional<BackupId> backup) {
        Properties notes = write(changes);
        backup.ifPresent(id -> notes.setProperty("backup", id.toString()));
        files.write(server, TRIAL, notes);
        folders.delete(server, CHANGES);
    }

    synchronized Optional<Trial> trial(ServerId server) {
        return folders.contains(server, TRIAL)
                ? Optional.of(new Trial(changes(server, TRIAL),
                        Optional.ofNullable(files.read(server, TRIAL).getProperty("backup"))
                                .map(id -> new BackupId(UUID.fromString(id)))))
                : Optional.empty();
    }

    /** @param again whether everything in it has to be made once more */
    synchronized void endTrial(ServerId server, boolean again, boolean stopped) {
        Optional<Trial> trial = trial(server);
        if (again && trial.isPresent()) {
            wait(server, trial.get().changes().then(changes(server)).stopped(stopped));
        }
        folders.delete(server, TRIAL);
        clearUploads(server, changes(server));
    }

    record Trial(Changes changes, Optional<BackupId> backup) {
    }

    synchronized Optional<Setback> setback(ServerId server) {
        Properties notes = files.read(server, SETBACK);
        return Optional.ofNullable(notes.getProperty("problem")).map(problem -> new Setback(ErrorCode.valueOf(problem),
                Boolean.parseBoolean(notes.getProperty("taken-back")), notes.getProperty("said", "").lines().toList()));
    }

    synchronized void setBack(ServerId server, Setback setback) {
        Properties notes = new Properties();
        notes.setProperty("problem", setback.problem().name());
        notes.setProperty("taken-back", String.valueOf(setback.takenBack()));
        notes.setProperty("said", String.join("\n", setback.said()));
        files.write(server, SETBACK, notes);
    }

    synchronized void forgetSetback(ServerId server) {
        folders.delete(server, SETBACK);
    }

    synchronized Updates updates(ServerId server) {
        Properties notes = files.read(server, UPDATES);
        Map<String, Release> releases = new HashMap<>();
        ModNotes reader = new ModNotes(notes);
        for (int i = 0;; i++) {
            Optional<Release> release = reader.readRelease(i + ".");
            if (release.isEmpty()) {
                break;
            }
            releases.put(release.get().project(), release.get());
        }
        return new Updates(Optional.ofNullable(notes.getProperty("looked-at")).map(Instant::parse), releases,
                Optional.ofNullable(notes.getProperty("software")));
    }

    synchronized void found(ServerId server, Updates updates) {
        Properties notes = new Properties();
        ModNotes writer = new ModNotes(notes);
        int i = 0;
        for (Release release : updates.releases().values()) {
            writer.write(i++ + ".", release);
        }
        updates.lookedAt().ifPresent(at -> notes.setProperty("looked-at", at.toString()));
        updates.software().ifPresent(build -> notes.setProperty("software", build));
        files.write(server, UPDATES, notes);
    }

    /**
     * Keeps a file that somebody has uploaded until it is wanted.
     *
     * @throws ChunkyardException with {@code MOD_FILE_WRONG} if this server could not load it
     */
    Mod upload(Server server, String file, InputStream content) {
        String path = UPLOADS + file;
        folders.save(server.id(), path, content);
        Optional<Label> label = label(server, path);
        if (label.isEmpty()) {
            folders.delete(server.id(), path);
            throw new ChunkyardException(ErrorCode.MOD_FILE_WRONG);
        }
        long size = folders.files(server.id()).stream()
                .filter(there -> there.path().equals(path)).mapToLong(ServerFile::size).sum();
        Mod mod = new Mod(file, label.get().name(), label.get().number(), label.get().friends(), true, true,
                sha1(server.id(), path).orElseThrow(), size, Instant.EPOCH, Optional.empty());
        return recognise(List.of(mod)).getFirst();
    }

    /** Empty if nobody has uploaded this file. */
    Optional<InputStream> uploaded(ServerId server, Mod mod) {
        return folders.open(server, UPLOADS + mod.file());
    }

    private void clearUploads(ServerId server, Changes needed) {
        Set<String> wanted = needed.wishes().values().stream().flatMap(Optional::stream).map(Mod::file)
                .collect(Collectors.toSet());
        trial(server).ifPresent(trial -> trial.changes().wishes().values().stream().flatMap(Optional::stream)
                .map(Mod::file).forEach(wanted::add));
        folders.files(server).stream()
                .map(ServerFile::path)
                .filter(path -> path.startsWith(UPLOADS) && !wanted.contains(path.substring(UPLOADS.length())))
                .forEach(path -> folders.delete(server, path));
    }

    /** The server has other files now, and nobody has asked yet to change those. */
    synchronized void forget(ServerId server) {
        List.of(CHANGES, TRIAL, SETBACK, OWN + "mods").forEach(path -> folders.delete(server, path));
    }

    private Map<String, Optional<Mod>> read(ServerId server, String path) {
        return read(files.read(server, path));
    }

    private static Map<String, Optional<Mod>> read(Properties notes) {
        Map<String, Optional<Mod>> mods = new LinkedHashMap<>();
        ModNotes reader = new ModNotes(notes);
        for (int i = 0; notes.containsKey(i + ".for"); i++) {
            mods.put(notes.getProperty(i + ".for"), reader.readMod(i + "."));
        }
        return mods;
    }

    private static Properties write(Map<String, Optional<Mod>> mods) {
        Properties notes = new Properties();
        ModNotes writer = new ModNotes(notes);
        int i = 0;
        for (Map.Entry<String, Optional<Mod>> entry : mods.entrySet()) {
            String start = i++ + ".";
            notes.setProperty(start + "for", entry.getKey());
            entry.getValue().ifPresent(mod -> writer.write(start, mod));
        }
        return notes;
    }
}
