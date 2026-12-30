package chunkyard.core.backup;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.job.JobRunner.Progress;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerFolders.Replacement;
import chunkyard.core.server.port.ServerFolders.ServerFile;

/** Copies the files of a server into the content store and back. */
final class ServerCopier {

    private static final Logger LOG = System.getLogger(ServerCopier.class.getName());

    /** They tell what happened, so nobody wants them to go back in time, and they never stand still. */
    private static final List<String> LEFT_OUT = List.of("logs/", "crash-reports/", "debug/");
    /** What somebody has planned for the next start, for example. It has nothing to do with going back in time. */
    private static final String PLANS = ".chunkyard/";
    /** Who may join is about people and not about the world. Nobody expects a ban to end with a griefed house. */
    private static final Set<String> PEOPLE = Set.of("whitelist.json", "ops.json", "banned-players.json",
            "banned-ips.json");
    private static final int ROUNDS = 5;

    private final ServerFolders folders;
    private final ContentStore contents;

    ServerCopier(ServerFolders folders, ContentStore contents) {
        this.folders = folders;
        this.contents = contents;
    }

    /**
     * Only reads files that changed since the backup before, which it can tell by their size and time.
     *
     * @param before the files of the backup before, if there is one
     * @param plans  whether this is all that will be left of the server, so that its plans have to be part of it
     */
    Copy save(ServerId server, Collection<SavedFile> before, boolean plans, Progress progress) {
        Map<String, SavedFile> known = byPath(before);
        Set<String> damaged = contents.damaged();
        Map<String, Long> stored = contents.all();
        stored.keySet().removeAll(damaged);
        Map<String, SavedFile> saved = new TreeMap<>();
        long newBytes = 0;
        boolean healed = false;
        // Files can still change, for example when a player leaves or the server ends. Those are copied again.
        for (int round = 1;; round++) {
            Map<String, ServerFile> files = filesOf(server, plans);
            saved.keySet().retainAll(files.keySet());
            List<ServerFile> open = files.values().stream()
                    .filter(file -> !saved.containsKey(file.path()) || !saved.get(file.path()).file().equals(file))
                    .toList();
            if (open.isEmpty()) {
                break;
            }
            if (round > ROUNDS) {
                LOG.log(Level.WARNING, open.size() + " files of the server " + server + " never stood still, such as "
                        + open.getFirst().path());
                break;
            }
            Meter meter = new Meter(open, round == 1 ? progress : percent -> progress.reached(99));
            for (ServerFile file : open) {
                SavedFile same = known.get(file.path());
                if (same != null && same.file().equals(file) && isStored(stored, same)) {
                    saved.put(file.path(), same);
                    meter.add(file.size());
                    continue;
                }
                Optional<SavedFile> read = read(server, file, meter);
                if (read.isEmpty()) {
                    continue;
                }
                if (!isStored(stored, read.get())) {
                    String content = read.get().content();
                    if (!contents.save(content, file.size(), () -> open(server, file).orElseGet(InputStream::nullInputStream))) {
                        continue;
                    }
                    if (damaged.contains(content)) {
                        contents.markIntact(content);
                        healed = true;
                    }
                    stored.put(content, file.size());
                    newBytes += file.size();
                }
                saved.put(file.path(), read.get());
            }
        }
        return new Copy(List.copyOf(saved.values()), newBytes, healed);
    }

    long sizeSince(ServerId server, Instant time) {
        return filesOf(server, false).values().stream()
                .filter(file -> file.modified().isAfter(time))
                .mapToLong(ServerFile::size)
                .sum();
    }

    /** Empty if the file is gone, or changed while it was read. */
    private Optional<SavedFile> read(ServerId server, ServerFile file, Meter meter) {
        Optional<InputStream> found = open(server, file);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        try (InputStream in = found.get()) {
            MessageDigest digest = VerifiedStream.sha256();
            byte[] buffer = new byte[1 << 16];
            long left = file.size();
            while (left > 0) {
                int read = in.read(buffer, 0, (int) Math.min(buffer.length, left));
                if (read < 0) {
                    return Optional.empty();
                }
                digest.update(buffer, 0, read);
                left -= read;
                meter.add(read);
            }
            return Optional.of(new SavedFile(file, VerifiedStream.name(digest)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Optional<InputStream> open(ServerId server, ServerFile file) {
        return folders.open(server, file.path());
    }

    void requireIntact(Collection<SavedFile> files) {
        Map<String, Long> stored = contents.all();
        stored.keySet().removeAll(contents.damaged());
        if (!files.stream().allMatch(file -> isStored(stored, file))) {
            throw new ChunkyardException(ErrorCode.BACKUP_DAMAGED);
        }
    }

    /**
     * Leaves the server as it is unless everything could be read.
     *
     * @param untouched folders of other worlds. They stay as they are, because nobody asked to go back in them
     * @param plans     whether to put back what was planned then as well
     */
    void putBack(ServerId server, Collection<SavedFile> files, Collection<String> untouched, boolean plans,
            Progress progress) {
        requireIntact(files);
        Map<String, ServerFile> now = filesOf(server, plans);
        Predicate<String> stays = path -> untouched.stream().anyMatch(folder -> path.startsWith(folder + "/"))
                || PEOPLE.contains(path) && now.containsKey(path) || !plans && path.startsWith(PLANS);
        List<SavedFile> different = files.stream()
                .filter(saved -> !saved.file().equals(now.get(saved.file().path())))
                .filter(saved -> !stays.test(saved.file().path()))
                .toList();
        Set<String> delete = new HashSet<>(now.keySet());
        delete.removeAll(byPath(files).keySet());
        delete.removeIf(stays);

        Meter meter = new Meter(different.stream().map(SavedFile::file).toList(), progress);
        try (Replacement replacement = folders.replaceFiles(server)) {
            for (SavedFile saved : different) {
                VerifiedStream stored = contents.open(saved.content(), saved.file().size(), meter::add);
                try (stored) {
                    replacement.add(saved.file(), stored);
                } catch (UncheckedIOException e) {
                    throw ContentStore.problem(stored, e);
                } catch (IOException e) {
                    throw new ChunkyardException(ErrorCode.BACKUPS_UNREACHABLE, e);
                }
            }
            finish(replacement, delete);
        }
    }

    private static void finish(Replacement replacement, Set<String> delete) {
        try {
            replacement.finish(delete);
        } catch (RuntimeException e) {
            throw new ChunkyardException(ErrorCode.STOPPED_HALFWAY, e);
        }
    }

    /** An ordinary zip. With Java installed, {@code java -jar server.jar} runs what is in it. */
    void zip(Collection<SavedFile> files, OutputStream out) throws IOException {
        ZipOutputStream zip = new ZipOutputStream(out);
        // Most of a world is compressed already.
        zip.setLevel(Deflater.BEST_SPEED);
        for (SavedFile saved : files) {
            ZipEntry entry = new ZipEntry(saved.file().path());
            entry.setTime(saved.file().modified().toEpochMilli());
            zip.putNextEntry(entry);
            try (InputStream stored = contents.open(saved.content(), saved.file().size(), read -> {
            })) {
                stored.transferTo(zip);
            }
            zip.closeEntry();
        }
        zip.finish();
    }

    private Map<String, ServerFile> filesOf(ServerId server, boolean plans) {
        Map<String, ServerFile> files = new TreeMap<>();
        for (ServerFile file : folders.files(server)) {
            if (LEFT_OUT.stream().noneMatch(file.path()::startsWith) && (plans || !file.path().startsWith(PLANS))) {
                files.put(file.path(), file);
            }
        }
        return files;
    }

    private static boolean isStored(Map<String, Long> stored, SavedFile file) {
        Long size = stored.get(file.content());
        return size != null && size == file.file().size();
    }

    private static Map<String, SavedFile> byPath(Collection<SavedFile> files) {
        Map<String, SavedFile> byPath = new TreeMap<>();
        files.forEach(file -> byPath.put(file.file().path(), file));
        return byPath;
    }

    /**
     * @param newBytes how much of it was not stored before
     * @param healed   whether it replaced damaged content, which other backups may need as well
     */
    record Copy(List<SavedFile> files, long newBytes, boolean healed) {

        long size() {
            return files.stream().mapToLong(saved -> saved.file().size()).sum();
        }
    }
}
