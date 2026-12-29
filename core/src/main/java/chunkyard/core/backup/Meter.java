package chunkyard.core.backup;

import java.util.Collection;

import chunkyard.core.job.JobRunner.Progress;
import chunkyard.core.server.port.ServerFolders.ServerFile;

/** Turns bytes into percent. It never says 100, because something always remains to be done after the last byte. */
final class Meter {

    private final long total;
    private final Progress progress;
    private long done;

    Meter(Collection<ServerFile> files, Progress progress) {
        this(files.stream().mapToLong(ServerFile::size).sum(), progress);
    }

    Meter(long total, Progress progress) {
        this.total = Math.max(1, total);
        this.progress = progress;
    }

    void add(long bytes) {
        done += bytes;
        progress.reached((int) Math.min(99, done * 100 / total));
    }
}
