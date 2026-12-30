package chunkyard.core.backup;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.backup.Backup.Reason;
import chunkyard.core.backup.ServerCopier.Copy;
import chunkyard.core.backup.port.BackupStorage;
import chunkyard.core.job.JobResult;
import chunkyard.core.job.JobRunner.Progress;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerFolders;

/**
 * All backups of all servers. It checks no permissions, so it is only for the use cases.
 *
 * <p>The storage is the only place that knows which backups there are. The list is read from there when it is first
 * needed, so it is also right after the database was lost.
 */
public final class BackupVault {

    private static final Logger LOG = System.getLogger(BackupVault.class.getName());
    private static final String INDEXES = "servers/";
    private static final long MILLIS_BETWEEN_TRIES = 200;

    private final BackupStorage storage;
    private final ContentStore contents;
    private final ServerCopier copier;
    /** Whoever needs content to stay holds the first lock, and the clean-up the second, as only it deletes content. */
    private final ReadWriteLock cleaning = new ReentrantReadWriteLock();
    /** Null until it was read. */
    private Map<BackupId, Backup> known;

    public BackupVault(BackupStorage storage, ServerFolders folders) {
        this.storage = storage;
        this.contents = new ContentStore(storage);
        this.copier = new ServerCopier(folders, contents);
    }

    public BackupPlace place() {
        return storage.place();
    }

    /** Newest first. */
    synchronized List<Backup> of(ServerId server) {
        return known().values().stream()
                .filter(backup -> backup.server().equals(server))
                .sorted(Comparator.comparing(Backup::at).reversed())
                .toList();
    }

    synchronized Backup get(ServerId server, BackupId id) {
        Backup backup = known().get(id);
        if (backup == null || !backup.server().equals(server)) {
            throw new ChunkyardException(ErrorCode.BACKUP_NOT_FOUND);
        }
        return backup;
    }

    /** What a server can go back to that has nothing else left. */
    Optional<Backup> lastIntact(ServerId server) {
        return of(server).stream().filter(backup -> !backup.damaged()).findFirst();
    }

    /** Every server that has a backup, also if nobody knows it anymore. */
    synchronized Set<ServerId> servers() {
        return known().values().stream().map(Backup::server).collect(Collectors.toSet());
    }

    /** What the server was like then. */
    Server describe(Backup backup) {
        return read(nameOf(backup), BackupIndex::readServer);
    }

    synchronized Optional<Instant> oldest() {
        return known().values().stream().map(Backup::at).min(Comparator.naturalOrder());
    }

    /** @param draft everything about the new backup except its size */
    JobResult save(Backup draft, Server server, Progress progress) {
        return whileContentStays(() -> {
            Copy copy = copier.save(server.id(), filesBefore(server.id()),
                    draft.reason() == Reason.BEFORE_ARCHIVING, progress);
            Backup backup = draft.size(copy.size());
            write(BackupIndex.of(backup, server, copy.files()));
            if (copy.healed()) {
                lookForDamage();
            }
            return new JobResult(0, 0, backup.size(), copy.newBytes());
        });
    }

    /** How many bytes of a server have changed since then. */
    long sizeSince(ServerId server, Instant time) {
        return copier.sizeSince(server, time);
    }

    private List<SavedFile> filesBefore(ServerId server) {
        Optional<Backup> newest = of(server).stream().findFirst();
        try {
            return newest.isPresent() ? read(newest.get()).files() : List.of();
        } catch (ChunkyardException e) {
            if (e.code() != ErrorCode.BACKUP_DAMAGED) {
                throw e;
            }
            // Then every file is read again.
            return List.of();
        }
    }

    /** Finds out before anything is changed whether a server could go back to this backup. */
    void requireIntact(Backup backup) {
        copier.requireIntact(read(backup).files());
    }

    /** @param untouched folders that stay as they are */
    void putBack(Backup backup, Collection<String> untouched, Progress progress) {
        whileContentStays(() -> {
            copier.putBack(backup.server(), read(backup).files(), untouched, false, progress);
            return null;
        });
    }

    /** For a server that has nothing left. */
    void bringBack(Backup backup, Progress progress) {
        whileContentStays(() -> {
            copier.putBack(backup.server(), read(backup).files(), List.of(), true, progress);
            return null;
        });
    }

    void zip(Backup backup, OutputStream out) throws IOException {
        Lock lock = cleaning.readLock();
        lock.lock();
        try {
            copier.zip(read(backup).files(), out);
        } finally {
            lock.unlock();
        }
    }

    Backup rename(ServerId server, BackupId id, Optional<String> name) {
        return whileContentStays(() -> {
            Backup backup = get(server, id).named(name);
            BackupIndex index = read(backup);
            write(new BackupIndex(backup, index.server(), index.files()));
            return backup;
        });
    }

    /** Its content stays until the next clean-up, because other backups may need it. */
    void delete(ServerId server, BackupId id) {
        storage.delete(nameOf(get(server, id)));
        synchronized (this) {
            known().remove(id);
        }
    }

    /** Also those with a name. */
    void deleteAll(ServerId server) {
        of(server).forEach(backup -> delete(server, backup.id()));
    }

    /**
     * Deletes the backups that are not worth keeping, and all content that no backup needs anymore.
     *
     * @param servers  the ones that people play on
     * @param archived the ones in the archive, which only keep their last backup and those with a name
     */
    JobResult cleanUp(Collection<ServerId> servers, KeepRule rule, Collection<ServerId> archived, ZoneId zone,
            Progress progress) throws InterruptedException {
        // Never waits in line for the lock, because everybody else would then have to wait behind it.
        while (!cleaning.writeLock().tryLock()) {
            progress.reached(0);
            Thread.sleep(MILLIS_BETWEEN_TRIES);
        }
        try {
            int deleted = 0;
            for (ServerId server : servers) {
                deleted += delete(server, rule.surplus(of(server), zone));
            }
            for (ServerId server : archived) {
                deleted += delete(server, KeepRule.ONLY_THE_LAST.surplus(
                        of(server).stream().filter(backup -> !backup.damaged()).toList(), zone));
            }
            return new JobResult(deleted, 0, deleteUnneeded(progress), 0);
        } finally {
            cleaning.writeLock().unlock();
        }
    }

    private int delete(ServerId server, List<Backup> backups) {
        backups.forEach(backup -> delete(server, backup.id()));
        return backups.size();
    }

    /** Asks the storage and not the list in here, as one unknown backup is enough to make a deletion wrong. */
    private long deleteUnneeded(Progress progress) {
        Set<String> needed = new HashSet<>();
        for (String name : storage.list(INDEXES).keySet()) {
            read(name, BackupIndex::read).files().forEach(file -> needed.add(file.content()));
        }
        Map<String, Long> unneeded = contents.all();
        unneeded.keySet().removeAll(needed);
        long freed = 0;
        Meter meter = new Meter(unneeded.size(), progress);
        for (Map.Entry<String, Long> content : unneeded.entrySet()) {
            contents.delete(content.getKey());
            freed += content.getValue();
            meter.add(1);
        }
        return freed;
    }

    /** Reads everything that belongs to one backup, and returns whether a server can really go back to it. */
    boolean verify(Backup backup, Progress progress) {
        return whileContentStays(() -> {
            Map<String, Long> needed = new HashMap<>();
            read(backup).files().forEach(file -> needed.put(file.content(), file.file().size()));
            Set<String> broken = lookForBroken(needed, progress);
            if (!broken.isEmpty()) {
                lookForDamage();
            }
            return broken.isEmpty();
        });
    }

    /** Reads everything that is stored, to find out whether it is still what it was. */
    JobResult check(Progress progress) {
        return whileContentStays(() -> {
            Set<String> names = storage.list(INDEXES).keySet();
            Map<String, Long> needed = new HashMap<>();
            int unreadable = 0;
            for (String name : names) {
                try {
                    read(name, BackupIndex::read).files().forEach(file -> needed.put(file.content(), file.file().size()));
                } catch (ChunkyardException e) {
                    if (e.code() != ErrorCode.BACKUP_DAMAGED) {
                        throw e;
                    }
                    unreadable++;
                }
            }
            lookForBroken(needed, progress);
            return new JobResult(names.size(), lookForDamage() + unreadable, 0, 0);
        });
    }

    /**
     * Marks what is not what it was, and returns it.
     *
     * @param needed the size of all content to read
     */
    private Set<String> lookForBroken(Map<String, Long> needed, Progress progress) {
        Set<String> damaged = contents.damaged();
        Map<String, Long> stored = contents.all();
        Set<String> broken = new HashSet<>();
        Meter meter = new Meter(needed.values().stream().mapToLong(Long::longValue).sum(), progress);
        needed.forEach((content, size) -> {
            if (!Objects.equals(stored.get(content), size) || !contents.isIntact(content, size, meter::add)) {
                LOG.log(Level.ERROR, "The content " + content + " in the backups is damaged");
                contents.markDamaged(content);
                broken.add(content);
            } else if (damaged.contains(content)) {
                contents.markIntact(content);
            }
        });
        return broken;
    }

    /** Returns how many backups need damaged content. */
    private synchronized int lookForDamage() {
        Set<String> damaged = contents.damaged();
        known().replaceAll((id, backup) -> backup.damaged(!damaged.isEmpty()
                && read(backup).files().stream().anyMatch(file -> damaged.contains(file.content()))));
        return (int) known.values().stream().filter(Backup::damaged).count();
    }

    private synchronized Map<BackupId, Backup> known() {
        if (known == null) {
            Map<BackupId, Backup> found = new HashMap<>();
            for (String name : storage.list(INDEXES).keySet()) {
                try {
                    Backup backup = read(name, BackupIndex::readBackup);
                    found.put(backup.id(), backup);
                } catch (ChunkyardException e) {
                    // One that makes no sense must not hide all the others. The log names it.
                    if (e.code() != ErrorCode.BACKUP_DAMAGED) {
                        throw e;
                    }
                }
            }
            known = found;
            try {
                lookForDamage();
            } catch (RuntimeException e) {
                known = null;
                throw e;
            }
        }
        return known;
    }

    private void write(BackupIndex index) {
        byte[] text = index.write();
        storage.save(nameOf(index.backup()), text.length, () -> new ByteArrayInputStream(text));
        synchronized (this) {
            known().put(index.backup().id(), index.backup());
        }
    }

    private BackupIndex read(Backup backup) {
        return read(nameOf(backup), BackupIndex::read);
    }

    private <T> T read(String name, Reader<T> reader) {
        try (InputStream index = storage.open(name)) {
            return reader.read(index);
        } catch (ChunkyardException e) {
            throw e;
        } catch (IOException e) {
            LOG.log(Level.ERROR, "The backup " + name + " cannot be read", e);
            throw new ChunkyardException(ErrorCode.BACKUPS_UNREACHABLE, e);
        } catch (RuntimeException e) {
            LOG.log(Level.ERROR, "The backup " + name + " makes no sense", e);
            throw new ChunkyardException(ErrorCode.BACKUP_DAMAGED, e);
        }
    }

    @FunctionalInterface
    private interface Reader<T> {
        T read(InputStream index) throws IOException;
    }

    private static String nameOf(Backup backup) {
        return INDEXES + backup.server() + "/" + backup.id();
    }

    private <T> T whileContentStays(Supplier<T> work) {
        Lock lock = cleaning.readLock();
        lock.lock();
        try {
            return work.get();
        } finally {
            lock.unlock();
        }
    }

    /** Whether the state before going back was already saved, by an attempt that Chunkyard could not finish. */
    boolean hasSavedBeforeGoingBack(ServerId server, Instant since) {
        return of(server).stream()
                .anyMatch(backup -> backup.reason() == Reason.BEFORE_GOING_BACK && !backup.at().isBefore(since));
    }
}
