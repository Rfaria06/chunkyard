package chunkyard.core.arrival;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.IntConsumer;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.LogLine;
import chunkyard.core.server.PropertyFiles;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.server.ServerStatus.Step;
import chunkyard.core.server.StartChanges;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerFolders.Replacement;
import chunkyard.core.server.port.ServerFolders.ServerFile;
import chunkyard.core.server.port.ServerFolders.Zip;
import chunkyard.core.world.WorldShelf;

/**
 * Puts what somebody has brought from another server in its place, right before the first start. The zip stays until all of it
 * is there, so the next try begins again if this one was interrupted. Everything after that is up to the other changes.
 */
public final class Unpacking implements StartChanges {

    static final String ZIP = ".chunkyard/import.zip";

    private final ServerFolders folders;
    private final WorldShelf worlds;
    private final PropertyFiles files;
    private final StartChanges others;

    /** @param others what else can change with a start */
    public Unpacking(ServerFolders folders, WorldShelf worlds, StartChanges others) {
        this.folders = folders;
        this.worlds = worlds;
        this.files = new PropertyFiles(folders);
        this.others = others;
    }

    @Override
    public Server make(Server server, Progress progress) {
        if (folders.contains(server.id(), ZIP)) {
            unpack(server.id(), progress.with(Step.What.UNPACK));
        }
        return others.make(server, progress);
    }

    private void unpack(ServerId server, IntConsumer progress) {
        progress.accept(0);
        Arrival arrival;
        try (Zip zip = folders.openZip(server, ZIP); Replacement replacement = folders.replaceFiles(server)) {
            arrival = new Arrival(zip);
            Map<String, ServerFile> found = new HashMap<>();
            zip.files().forEach(file -> found.put(file.path(), file));
            long size = Math.max(1, arrival.size());
            long[] done = new long[1];
            for (Map.Entry<String, String> target : arrival.targets().entrySet()) {
                ServerFile file = found.get(target.getKey());
                try (InputStream content = new Counting(zip.open(target.getKey()), read -> {
                    done[0] += read;
                    progress.accept((int) Math.min(100, done[0] * 100 / size));
                })) {
                    replacement.add(new ServerFile(target.getValue(), file.size(), file.modified()), content);
                } catch (IOException | UncheckedIOException e) {
                    throw new ChunkyardException(ErrorCode.UPLOAD_BROKEN, e);
                }
            }
            replacement.finish(List.of());
        }
        if (arrival.onlyWorld()) {
            arrival.name().filter(WorldShelf::isName)
                    .ifPresent(name -> worlds.note(server, arrival.world(), Map.of(WorldShelf.NAME, name), Set.of()));
        } else {
            Properties properties = files.read(server, ServerProperties.FILE);
            properties.setProperty("level-name", arrival.world());
            files.write(server, ServerProperties.FILE, properties);
        }
        folders.delete(server, ZIP);
    }

    @Override
    public void worked(Server server) {
        others.worked(server);
    }

    @Override
    public boolean failed(Server server, List<LogLine> log) {
        return others.failed(server, log);
    }

    @Override
    public Server takeBack(Server server, Progress progress) {
        return others.takeBack(server, progress);
    }

    @Override
    public void forget(ServerId server) {
        others.forget(server);
    }

    /** Tells how much was read. */
    private static final class Counting extends FilterInputStream {

        private final IntConsumer progress;

        Counting(InputStream in, IntConsumer progress) {
            super(in);
            this.progress = progress;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = super.read(buffer, offset, length);
            if (read > 0) {
                progress.accept(read);
            }
            return read;
        }
    }
}
