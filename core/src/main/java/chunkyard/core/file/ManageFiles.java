package chunkyard.core.file;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.file.Entry.Kind;
import chunkyard.core.file.port.SyntaxCheck;
import chunkyard.core.server.CheckedDownload;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerFolders.ServerFile;
import chunkyard.core.world.WorldShelf;

/**
 * The files of a server, for the settings that Chunkyard does not know. What has a better place in Chunkyard or would
 * break the server can be read but not changed here, and programs are not even shown.
 */
@UseCase
public final class ManageFiles {

    private static final int MOST_BYTES = 512 * 1024;
    private static final int MOST_EARLIER = 10;
    private static final String EARLIER = ".chunkyard/earlier/";

    /** The programs, and what Chunkyard keeps for itself. */
    private static final Pattern HIDDEN = Pattern.compile(
            "(?:\\.[^/]*|libraries|versions|cache|[^/]*\\.jar|(?:chunkyard|fabric-server)[^/]*\\.properties"
                    + "|eula\\.txt|session\\.lock)(?:/.*)?");
    /** A server writes them from its memory, and Chunkyard has a page for them. */
    private static final Set<String> PEOPLE = Set.of("whitelist.json", "ops.json", "banned-players.json",
            "banned-ips.json", "usercache.json");
    private static final Pattern REPORTS = Pattern.compile("(?:logs|crash-reports|debug)/.*|[^/]*\\.log");
    private static final Pattern NAME = Pattern.compile("[^\\p{Cntrl}/\\\\:*?\"<>|]{1,120}");
    private static final Pattern NO_TEXT = Pattern.compile(
            ".*\\.(?:jar|disabled|zip|gz|png|jpe?g|gif|webp|ogg|dat|dat_old|nbt|mca|mcc|db|sqlite|h2|lock|class|so|dll)");
    private static final String ZIPPED_LOG = ".log.gz";
    private static final String LOGS = "logs/";

    private final ServerFleet fleet;
    private final ServerFolders folders;
    private final ServerProperties properties;
    private final WorldShelf worlds;
    private final SyntaxCheck syntax;
    private final Diary diary;
    private final InstantSource clock;

    public ManageFiles(ServerFleet fleet, ServerFolders folders, ServerProperties properties, WorldShelf worlds,
            SyntaxCheck syntax, Diary diary, InstantSource clock) {
        this.fleet = fleet;
        this.folders = folders;
        this.properties = properties;
        this.worlds = worlds;
        this.syntax = syntax;
        this.diary = diary;
        this.clock = clock;
    }

    /** @param folder empty for the server's own folder */
    public List<Entry> list(Actor actor, ServerId id, String folder) {
        actor.requireAdmin();
        Server server = fleet.now(id).server();
        String start = folder.isEmpty() ? "" : valid(folder) + "/";
        List<String> worldFolders = worldFolders(id);
        Map<String, Entry> entries = new TreeMap<>(Comparator.comparing((String path) -> path.toLowerCase(Locale.ROOT))
                .thenComparing(Comparator.naturalOrder()));
        for (ServerFile file : folders.files(id)) {
            if (!file.path().startsWith(start) || HIDDEN.matcher(file.path()).matches()) {
                continue;
            }
            int slash = file.path().indexOf('/', start.length());
            String path = slash < 0 ? file.path() : file.path().substring(0, slash);
            Kind kind = slash < 0 ? kindOf(server, file.path(), worldFolders) : Kind.FOLDER;
            entries.merge(path, new Entry(path, kind, slash < 0 ? 0 : 1, file.size(), file.modified()),
                    (one, other) -> new Entry(path, Kind.FOLDER, one.files() + other.files(), one.size() + other.size(),
                            one.modified().isAfter(other.modified()) ? one.modified() : other.modified()));
        }
        return List.copyOf(entries.values());
    }

    private Kind kindOf(Server server, String path, List<String> worldFolders) {
        if (path.endsWith(ZIPPED_LOG) && REPORTS.matcher(path).matches()) {
            return Kind.READ_ONLY;
        }
        if (NO_TEXT.matcher(path).matches()) {
            return Kind.OTHER;
        }
        return isProtected(server, path, worldFolders) ? Kind.READ_ONLY : Kind.TEXT;
    }

    private List<String> worldFolders(ServerId server) {
        return worlds.names(server).stream().flatMap(world -> WorldShelf.foldersOf(world).stream()).toList();
    }

    /** A world is more than a few files, so nobody should touch one of them. Data packs are made to be put there. */
    private static boolean isProtected(Server server, String path, List<String> worldFolders) {
        boolean inWorld = worldFolders.stream()
                .anyMatch(world -> path.startsWith(world + "/") && !path.startsWith(world + "/datapacks/"));
        boolean isMod = server.kind().extras()
                .filter(extras -> path.matches(Pattern.quote(extras) + "/[^/]*\\.jar(?:\\.disabled)?")).isPresent();
        return inWorld || isMod || PEOPLE.contains(path) || REPORTS.matcher(path).matches()
                || HIDDEN.matcher(path).matches();
    }

    public TextFile open(Actor actor, ServerId id, String path) {
        actor.requireAdmin();
        Server server = fleet.now(id).server();
        String file = valid(path);
        if (HIDDEN.matcher(file).matches()) {
            throw new ChunkyardException(ErrorCode.FILE_NOT_FOUND);
        }
        Text text = read(id, file);
        return new TextFile(file, text.content(), stateOf(text.content()),
                text.cut() || kindOf(server, file, worldFolders(id)) != Kind.TEXT, text.cut(), earlier(id, file));
    }

    /**
     * Changes a file and keeps what was in it before. Most of what reads such files only does so when the server starts.
     *
     * @param state  of the text that was changed, see {@link TextFile}
     * @param anyway whether to save it although it has a mistake
     * @return what is wrong with it. Then nothing was saved
     */
    public Optional<Mistake> save(Actor actor, ServerId id, String path, String text, String state, boolean anyway) {
        actor.requireAdmin();
        Server server = fleet.now(id).server();
        String file = valid(path);
        if (kindOf(server, file, worldFolders(id)) != Kind.TEXT || text.length() > MOST_BYTES) {
            throw new ChunkyardException(ErrorCode.FILE_NOT_EDITABLE);
        }
        Text before = read(id, file);
        if (before.cut()) {
            throw new ChunkyardException(ErrorCode.FILE_NOT_EDITABLE);
        }
        if (!stateOf(before.content()).equals(state)) {
            throw new ChunkyardException(ErrorCode.FILE_CHANGED);
        }
        Optional<Mistake> mistake = anyway ? Optional.empty() : syntax.check(file, text, before.content());
        if (mistake.isEmpty() && !text.equals(before.content())) {
            keep(id, file, before.content());
            if (file.equals(ServerProperties.FILE)) {
                properties.changeText(id, text);
            } else {
                folders.write(id, file, text);
            }
            diary.note(actor, server, What.FILE_CHANGED, file);
        }
        return mistake;
    }

    /** What was in a file before somebody changed it here at this moment. */
    public String earlier(Actor actor, ServerId id, String path, Instant changed) {
        actor.requireAdmin();
        return folders.read(fleet.now(id).server().id(), EARLIER + valid(path) + "/" + changed.toEpochMilli())
                .orElseThrow(() -> new ChunkyardException(ErrorCode.FILE_NOT_FOUND));
    }

    /** Takes the place of a file with the same name. */
    public void upload(Actor actor, ServerId id, String folder, String name, InputStream content) {
        actor.requireAdmin();
        Server server = fleet.now(id).server();
        if (!NAME.matcher(name).matches()) {
            throw new ChunkyardException(ErrorCode.FILE_PATH_INVALID);
        }
        String path = valid(folder.isEmpty() ? name : folder + "/" + name);
        if (isProtected(server, path, worldFolders(id)) || path.equals(ServerProperties.FILE)) {
            throw new ChunkyardException(ErrorCode.FILE_NOT_EDITABLE);
        }
        folders.save(id, path, content);
        diary.note(actor, server, What.FILE_UPLOADED, path);
    }

    /** Only a single file. Its text is kept like before a change. */
    public void delete(Actor actor, ServerId id, String path) {
        actor.requireAdmin();
        Server server = fleet.now(id).server();
        String file = valid(path);
        if (isProtected(server, file, worldFolders(id)) || file.equals(ServerProperties.FILE)) {
            throw new ChunkyardException(ErrorCode.FILE_NOT_EDITABLE);
        }
        if (folders.files(id).stream().noneMatch(there -> there.path().equals(file))) {
            throw new ChunkyardException(ErrorCode.FILE_NOT_FOUND);
        }
        if (!NO_TEXT.matcher(file).matches()) {
            try {
                Text text = read(id, file);
                if (!text.cut()) {
                    keep(id, file, text.content());
                }
            } catch (ChunkyardException e) {
                // It was no text after all.
            }
        }
        folders.delete(id, file);
        diary.note(actor, server, What.FILE_DELETED, file);
    }

    /** @throws ChunkyardException with {@code FILE_NOT_FOUND}, which can only be told before a download begins */
    public void requireThere(Actor actor, ServerId id, String path) {
        String file = valid(path);
        if (file.startsWith(LOGS)) {
            // The console tells the same.
            actor.requireHelper(id);
        } else {
            actor.requireAdmin();
        }
        ServerId server = fleet.now(id).server().id();
        if (HIDDEN.matcher(file).matches() || !folders.contains(server, file)) {
            throw new ChunkyardException(ErrorCode.FILE_NOT_FOUND);
        }
    }

    public void download(Actor actor, ServerId id, String path, OutputStream out) throws IOException {
        requireThere(actor, id, path);
        String file = valid(path);
        try (InputStream in = folders.open(fleet.now(id).server().id(), file)
                .orElseThrow(() -> new ChunkyardException(ErrorCode.FILE_NOT_FOUND))) {
            in.transferTo(out);
        }
    }

    /** Of a long file, only the end is read, as that is what matters in a log. */
    private Text read(ServerId server, String path) {
        if (path.equals(ServerProperties.FILE)) {
            return new Text(properties.text(server), false);
        }
        InputStream file = folders.open(server, path)
                .orElseThrow(() -> new ChunkyardException(ErrorCode.FILE_NOT_FOUND));
        try (InputStream in = path.endsWith(ZIPPED_LOG) ? new GZIPInputStream(file) : file) {
            byte[] bytes = in.readNBytes(MOST_BYTES);
            byte[] more = in.readNBytes(MOST_BYTES);
            boolean cut = more.length > 0;
            while (more.length > 0) {
                byte[] both = new byte[bytes.length + more.length];
                System.arraycopy(bytes, 0, both, 0, bytes.length);
                System.arraycopy(more, 0, both, bytes.length, more.length);
                bytes = Arrays.copyOfRange(both, Math.max(0, both.length - MOST_BYTES), both.length);
                more = in.readNBytes(MOST_BYTES);
            }
            return new Text(decode(bytes, cut || REPORTS.matcher(path).matches()), cut);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** @param forgiving whether letters that cannot be read are fine, as the text is never saved again */
    private static String decode(byte[] bytes, boolean forgiving) {
        CodingErrorAction action = forgiving ? CodingErrorAction.REPLACE : CodingErrorAction.REPORT;
        try {
            String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(action).onUnmappableCharacter(action)
                    .decode(ByteBuffer.wrap(bytes)).toString();
            if (text.indexOf('\0') < 0) {
                return text;
            }
        } catch (CharacterCodingException e) {
            // Then it is no text either.
        }
        throw new ChunkyardException(ErrorCode.FILE_NOT_EDITABLE);
    }

    private record Text(String content, boolean cut) {
    }

    private static String stateOf(String text) {
        return HexFormat.of().formatHex(
                CheckedDownload.digest("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
    }

    private void keep(ServerId server, String path, String text) {
        List<Instant> earlier = earlier(server, path);
        for (int i = MOST_EARLIER - 1; i < earlier.size(); i++) {
            folders.delete(server, EARLIER + path + "/" + earlier.get(i).toEpochMilli());
        }
        folders.write(server, EARLIER + path + "/" + clock.instant().toEpochMilli(), text);
    }

    private List<Instant> earlier(ServerId server, String path) {
        String start = EARLIER + path + "/";
        List<Instant> earlier = new ArrayList<>();
        for (ServerFile file : folders.files(server)) {
            if (file.path().startsWith(start) && file.path().substring(start.length()).matches("\\d+")) {
                earlier.add(Instant.ofEpochMilli(Long.parseLong(file.path().substring(start.length()))));
            }
        }
        earlier.sort(Comparator.reverseOrder());
        return earlier;
    }

    /** Only the way down from the server's folder. */
    private static String valid(String path) {
        String[] parts = path.split("/", -1);
        for (String part : parts) {
            if (!NAME.matcher(part).matches() || part.equals(".") || part.equals("..")) {
                throw new ChunkyardException(ErrorCode.FILE_PATH_INVALID);
            }
        }
        return path;
    }
}
