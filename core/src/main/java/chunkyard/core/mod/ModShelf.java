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
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.function.Supplier;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.backup.BackupId;
import chunkyard.core.mod.port.JarReader;
import chunkyard.core.mod.port.JarReader.Label;
import chunkyard.core.server.CheckedDownload;
import chunkyard.core.server.MemoryRange;
import chunkyard.core.server.PropertyFiles;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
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
    private static final String MODPACK = "chunkyard-modpack.properties";
    private static final String OWN = ".chunkyard/";
    private static final String CHANGES = OWN + "mod-changes.properties";
    private static final String TRIAL = OWN + "mod-trial.properties";
    /** What waited when the server got another version of Minecraft. It would only fit the one from before. */
    private static final String EARLIER = OWN + "mod-changes-earlier.properties";
    private static final String UPDATES = OWN + "mod-updates.properties";
    private static final String SETBACK = OWN + "mod-setback.properties";
    private static final String UPGRADE_SETBACK = OWN + "upgrade-setback.properties";
    private static final String MODPACK_WISH = OWN + "modpack-wish.properties";
    private static final String MODPACK_SETBACK = OWN + "modpack-setback.properties";
    private static final String UPLOADS = OWN + "mods/";
    /** What a modpack needs and only a person can download. */
    private static final String BROUGHT = OWN + "modpack-files/";

    private final ServerFolders folders;
    private final PropertyFiles files;
    /** Updates from CurseForge, which nobody may write down. */
    private final Map<ServerId, List<Release>> unwritten = new ConcurrentHashMap<>();
    /** How many people bring files right now, for changes that are not written down yet. */
    private final Map<ServerId, Integer> bringing = new HashMap<>();
    private final Set<ServerId> toClear = new HashSet<>();
    private final ModCatalogs catalog;
    private final JarReader jars;

    public ModShelf(ServerFolders folders, ModCatalogs catalog, JarReader jars) {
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
                mods.add(mod.on() == on ? mod : mod.on(on));
            } else {
                look(server, file, name, on, mod == null || mod.chosen()).ifPresent(strangers::add);
            }
        }
        mods.addAll(recognise(server.kind(), strangers));
        Map<String, String> packed = modpack(server.id()).map(Modpack::files).orElse(Map.of());
        mods.replaceAll(mod -> mod.packed(mod.sha1().equals(packed.get(folderOf(server) + mod.file()))));
        mods.sort(Comparator.comparing(Mod::name, String.CASE_INSENSITIVE_ORDER));
        if (!Set.copyOf(mods).equals(Set.copyOf(known.values()))) {
            install(server.id(), mods);
        }
        return mods;
    }

    /**
     * How much memory suits the server, in megabytes.
     *
     * @param possible what a server can have here
     */
    public int memoryFor(Server server, MemoryRange possible) {
        return possible.suiting(server.kind().changesTheGameOfFriends()
                ? (int) installed(server).stream().filter(Mod::on).count() : 0);
    }

    /** Asks the catalog once more about the files it did not know. */
    synchronized void recogniseAgain(Server server) {
        List<Mod> mods = installed(server);
        List<Mod> recognised = new ArrayList<>(mods.stream().filter(mod -> mod.release().isPresent()).toList());
        recognised.addAll(recognise(server.kind(), mods.stream().filter(mod -> mod.release().isEmpty()).toList()));
        if (!Set.copyOf(recognised).equals(Set.copyOf(mods))) {
            install(server.id(), recognised);
        }
    }

    private static String folderOf(Server server) {
        return server.kind().extras().map(name -> name + "/").orElse("");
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
                .orElseGet(() -> new Label("", name.substring(0, name.length() - JAR.length()), "", Friends.CAN_ADD_IT));
        return Optional.of(new Mod(name, label.name(), label.number(), label.friends(), on, false, chosen, false,
                sha1.get(), file.size(), file.modified(), Optional.empty()));
    }

    /** What a file says about itself. Empty if it says nothing that this kind of server understands. */
    Optional<Label> label(Server server, String path) {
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

    /** Empty if there is no such file. */
    Optional<String> sha1(ServerId server, String path) {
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

    private List<Mod> recognise(ServerKind kind, List<Mod> strangers) {
        if (strangers.isEmpty()) {
            return List.of();
        }
        Map<String, Release> found;
        try {
            found = catalog.recognise(kind, strangers.stream().map(Mod::sha1).toList());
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
     * @param backup  holds everything as it was before. Empty if there was nothing to lose
     * @param version the other version of Minecraft that the server gets, if it gets one
     * @param modpack the version of a modpack that it gets, if it gets one
     */
    synchronized void startTrial(ServerId server, Changes changes, Optional<BackupId> backup, Optional<String> version,
            Optional<String> modpack) {
        Properties notes = write(changes);
        backup.ifPresent(id -> notes.setProperty("backup", id.toString()));
        version.ifPresent(name -> notes.setProperty("version", name));
        modpack.ifPresent(number -> notes.setProperty("modpack", number));
        if (version.isPresent() || modpack.isPresent()) {
            files.write(server, EARLIER, write(changes(server)));
        }
        files.write(server, TRIAL, notes);
        folders.delete(server, CHANGES);
    }

    synchronized Optional<Trial> trial(ServerId server) {
        if (!folders.contains(server, TRIAL)) {
            return Optional.empty();
        }
        Properties notes = files.read(server, TRIAL);
        return Optional.of(new Trial(changes(server, TRIAL),
                Optional.ofNullable(notes.getProperty("backup")).map(id -> new BackupId(UUID.fromString(id))),
                Optional.ofNullable(notes.getProperty("version")), Optional.ofNullable(notes.getProperty("modpack"))));
    }

    /**
     * @param again whether it has not worked out, so that everything waits once more. After another version of Minecraft or
     *              of a modpack, that is only what has waited before
     */
    synchronized void endTrial(ServerId server, boolean again, boolean stopped) {
        Optional<Trial> trial = trial(server);
        if (again && trial.isPresent()) {
            Changes waiting = trial.get().version().isPresent() || trial.get().modpack().isPresent()
                    ? changes(server, EARLIER)
                    : trial.get().changes().then(changes(server));
            wait(server, waiting.stopped(stopped));
        }
        folders.delete(server, TRIAL);
        folders.delete(server, EARLIER);
        clearUploads(server, changes(server));
    }

    /**
     * @param version the other version of Minecraft that the server got with it, if it got one
     * @param modpack the version of a modpack that it got with it, if it got one
     */
    record Trial(Changes changes, Optional<BackupId> backup, Optional<String> version, Optional<String> modpack) {
    }

    /** What the server is made from, unless somebody has chosen all of its mods. */
    public synchronized Optional<Modpack> modpack(ServerId server) {
        Properties notes = files.read(server, MODPACK);
        if (!notes.containsKey("project")) {
            return Optional.empty();
        }
        Map<String, String> put = new HashMap<>();
        for (int i = 0; notes.containsKey(i + ".path"); i++) {
            put.put(notes.getProperty(i + ".path"), notes.getProperty(i + ".sha1"));
        }
        ModNotes reader = new ModNotes(notes);
        List<Mod> leftOut = new ArrayList<>();
        for (int i = 0;; i++) {
            Optional<Mod> mod = reader.readMod("left-out." + i + ".");
            if (mod.isEmpty()) {
                break;
            }
            leftOut.add(mod.get());
        }
        return Optional.of(new Modpack(Source.valueOf(notes.getProperty("source")), notes.getProperty("project"),
                notes.getProperty("release"), notes.getProperty("name"), notes.getProperty("number"),
                ModNotes.link(notes.getProperty("page")), put, leftOut));
    }

    synchronized void install(ServerId server, Modpack modpack) {
        Properties notes = new Properties();
        notes.setProperty("source", modpack.source().name());
        notes.setProperty("project", modpack.project());
        notes.setProperty("release", modpack.release());
        notes.setProperty("name", modpack.name());
        notes.setProperty("number", modpack.number());
        notes.setProperty("page", modpack.page());
        int i = 0;
        for (Map.Entry<String, String> file : modpack.files().entrySet()) {
            notes.setProperty(i + ".path", file.getKey());
            notes.setProperty(i++ + ".sha1", file.getValue());
        }
        ModNotes writer = new ModNotes(notes);
        for (int left = 0; left < modpack.leftOut().size(); left++) {
            writer.write("left-out." + left + ".", modpack.leftOut().get(left));
        }
        files.write(server, MODPACK, notes);
    }

    /** Whether a modpack decides about the server, also if it only gets it with its first start. */
    public boolean hasModpack(ServerId server) {
        return modpack(server).isPresent() || wish(server).isPresent();
    }

    /** What a new server gets with its first start. */
    synchronized Optional<ModpackWish> wish(ServerId server) {
        Properties notes = files.read(server, MODPACK_WISH);
        return notes.containsKey("project")
                ? Optional.of(new ModpackWish(Source.valueOf(notes.getProperty("source")), notes.getProperty("project"),
                        notes.getProperty("release")))
                : Optional.empty();
    }

    synchronized void wish(ServerId server, ModpackWish wish) {
        Properties notes = new Properties();
        notes.setProperty("source", wish.source().name());
        notes.setProperty("project", wish.project());
        notes.setProperty("release", wish.release());
        files.write(server, MODPACK_WISH, notes);
    }

    synchronized void forgetWish(ServerId server) {
        folders.delete(server, MODPACK_WISH);
    }

    /** Keeps a file for a modpack that somebody has downloaded by hand. */
    void bring(ServerId server, String file, InputStream content) {
        folders.save(server, BROUGHT + file, content);
    }

    Optional<InputStream> brought(ServerId server, String file) {
        return folders.open(server, BROUGHT + file);
    }

    Optional<String> sha1OfBrought(ServerId server, String file) {
        return sha1(server, BROUGHT + file);
    }

    void removeBrought(ServerId server, String file) {
        folders.delete(server, BROUGHT + file);
    }

    /** The modpack has all of them by now. */
    void forgetBrought(ServerId server) {
        folders.delete(server, OWN + "modpack-files");
    }

    /** Why the server did not get another version of its modpack the last time that somebody wanted one. */
    synchronized Optional<UpgradeSetback> modpackSetback(ServerId server) {
        return upgradeSetback(server, MODPACK_SETBACK);
    }

    synchronized void setBackModpack(ServerId server, UpgradeSetback setback) {
        setBack(server, MODPACK_SETBACK, setback);
    }

    synchronized void forgetModpackSetback(ServerId server) {
        folders.delete(server, MODPACK_SETBACK);
    }

    synchronized Optional<Setback> setback(ServerId server) {
        return setback(files.read(server, SETBACK));
    }

    private static Optional<Setback> setback(Properties notes) {
        return Optional.ofNullable(notes.getProperty("problem")).map(problem -> new Setback(ErrorCode.valueOf(problem),
                Boolean.parseBoolean(notes.getProperty("taken-back")), notes.getProperty("said", "").lines().toList()));
    }

    synchronized void setBack(ServerId server, Setback setback) {
        files.write(server, SETBACK, write(setback));
    }

    private static Properties write(Setback setback) {
        Properties notes = new Properties();
        notes.setProperty("problem", setback.problem().name());
        notes.setProperty("taken-back", String.valueOf(setback.takenBack()));
        notes.setProperty("said", String.join("\n", setback.said()));
        return notes;
    }

    synchronized void forgetSetback(ServerId server) {
        folders.delete(server, SETBACK);
    }

    /** Why the server did not get another version of Minecraft the last time that somebody wanted one. */
    public synchronized Optional<UpgradeSetback> upgradeSetback(ServerId server) {
        return upgradeSetback(server, UPGRADE_SETBACK);
    }

    private Optional<UpgradeSetback> upgradeSetback(ServerId server, String path) {
        Properties notes = files.read(server, path);
        return setback(notes).map(setback -> new UpgradeSetback(notes.getProperty("version", ""), setback));
    }

    synchronized void setBack(ServerId server, UpgradeSetback setback) {
        setBack(server, UPGRADE_SETBACK, setback);
    }

    private void setBack(ServerId server, String path, UpgradeSetback setback) {
        Properties notes = write(setback.setback());
        notes.setProperty("version", setback.version());
        files.write(server, path, notes);
    }

    public synchronized void forgetUpgradeSetback(ServerId server) {
        folders.delete(server, UPGRADE_SETBACK);
    }

    /** Whether nothing was forgotten since Chunkyard looked for updates, because it was not allowed to write it down. */
    boolean remembersUpdates(Server server) {
        return unwritten.containsKey(server.id()) || installed(server).stream()
                .noneMatch(mod -> mod.release().filter(release -> release.source() != Source.MODRINTH).isPresent());
    }

    /** Knows nothing if somebody looked for another version of Minecraft, because none of that would fit. */
    synchronized Updates updates(Server server) {
        Properties notes = files.read(server.id(), UPDATES);
        if (!server.version().equals(notes.getProperty("version"))) {
            return Updates.UNKNOWN;
        }
        Map<String, Release> releases = new HashMap<>();
        ModNotes reader = new ModNotes(notes);
        for (int i = 0;; i++) {
            Optional<Release> release = reader.readRelease(i + ".");
            if (release.isEmpty()) {
                break;
            }
            releases.put(release.get().project(), release.get());
        }
        unwritten.getOrDefault(server.id(), List.of()).forEach(release -> releases.put(release.project(), release));
        return new Updates(Optional.ofNullable(notes.getProperty("looked-at")).map(Instant::parse), releases,
                Optional.ofNullable(notes.getProperty("software")));
    }

    synchronized void found(Server server, Updates updates) {
        Properties notes = new Properties();
        notes.setProperty("version", server.version());
        ModNotes writer = new ModNotes(notes);
        int i = 0;
        for (Release release : updates.releases().values()) {
            if (release.source() == Source.MODRINTH) {
                writer.write(i++ + ".", release);
            }
        }
        unwritten.put(server.id(), updates.releases().values().stream()
                .filter(release -> release.source() != Source.MODRINTH).toList());
        updates.lookedAt().ifPresent(at -> notes.setProperty("looked-at", at.toString()));
        updates.software().ifPresent(build -> notes.setProperty("software", build));
        files.write(server.id(), UPDATES, notes);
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
        Mod mod = Mod.unknown(label.get(), file, sha1(server.id(), path).orElseThrow(), size);
        return recognise(server.kind(), List.of(mod)).getFirst();
    }

    /** Gets a mod without giving it to the server, and returns where it is. */
    String fetch(ServerId server, Mod mod, Supplier<InputStream> source) {
        String path = UPLOADS + mod.file();
        if (sha1(server, path).filter(mod.sha1()::equals).isEmpty()) {
            folders.save(server, path, source.get());
        }
        return path;
    }

    /** Empty if nobody has uploaded this file. */
    Optional<InputStream> uploaded(ServerId server, Mod mod) {
        return folders.open(server, UPLOADS + mod.file());
    }

    /** Whether it is this file, and not only one with the same name. */
    boolean isUploaded(ServerId server, Mod mod) {
        return sha1(server, UPLOADS + mod.file()).filter(mod.sha1()::equalsIgnoreCase).isPresent();
    }

    Optional<Label> labelOfUploaded(Server server, Mod mod) {
        return label(server, UPLOADS + mod.file());
    }

    /**
     * Keeps a file that only a person can download.
     *
     * @param wanted the ones that it could be
     * @throws ChunkyardException with {@code MOD_FILE_OTHER} if it is none of them
     */
    synchronized void bring(ServerId server, List<Mod> wanted, InputStream content) {
        String arrived = UPLOADS + "arrived";
        folders.save(server, arrived, content);
        try {
            String sha1 = sha1(server, arrived).orElseThrow();
            Mod mod = wanted.stream().filter(one -> one.sha1().equalsIgnoreCase(sha1)).findFirst()
                    .orElseThrow(() -> new ChunkyardException(ErrorCode.MOD_FILE_OTHER));
            folders.save(server, UPLOADS + mod.file(), folders.open(server, arrived).orElseThrow());
        } finally {
            folders.delete(server, arrived);
        }
    }

    /**
     * Files arrive before anything says what they are for, so until the change is written down, nobody clears them away. That
     * could be somebody else who changes something, or the server when it is online with its last changes.
     *
     * @param change gets files and writes down what they are for
     */
    <T> T whileFilesArrive(ServerId server, Supplier<T> change) {
        synchronized (this) {
            bringing.merge(server, 1, Integer::sum);
        }
        try {
            return change.get();
        } finally {
            synchronized (this) {
                boolean last = bringing.computeIfPresent(server, (_, people) -> people == 1 ? null : people - 1) == null;
                if (last && toClear.remove(server)) {
                    clearUploads(server, changes(server));
                }
            }
        }
    }

    private void clearUploads(ServerId server, Changes needed) {
        if (bringing.containsKey(server)) {
            toClear.add(server);
            return;
        }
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
        List.of(CHANGES, TRIAL, EARLIER, SETBACK, UPGRADE_SETBACK, MODPACK_SETBACK, OWN + "mods")
                .forEach(path -> folders.delete(server, path));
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
