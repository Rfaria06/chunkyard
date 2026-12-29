package chunkyard.core.server;

import java.time.InstantSource;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import chunkyard.core.server.port.MinecraftReleases;
import chunkyard.core.server.port.MinecraftReleases.ServerProgram;
import chunkyard.core.server.port.ServerFolders;
import chunkyard.core.server.port.ServerSoftware;
import chunkyard.core.server.port.ServerSoftware.Build;
import chunkyard.core.server.port.ServerSoftware.Part;

/**
 * The programs in the folder of every server: Minecraft, and what makes it take plugins or mods. What is there is noted
 * in the folder as well, so that it is still right after going back to a backup.
 */
public final class ServerPrograms {

    private static final String NOTES = "chunkyard-software.properties";
    private static final String BUILD = "build";
    private static final String FILES = "files";
    private static final String ARGUMENTS = "arguments";
    private static final String SEPARATOR = "\n";

    private final MinecraftReleases releases;
    private final Map<ServerKind, ServerSoftware> software = new EnumMap<>(ServerKind.class);
    private final ServerFolders folders;
    private final PropertyFiles files;
    private final InstantSource clock;

    public ServerPrograms(MinecraftReleases releases, Collection<ServerSoftware> software, ServerFolders folders,
            InstantSource clock) {
        this.releases = releases;
        software.forEach(one -> this.software.put(one.kind(), one));
        this.folders = folders;
        this.files = new PropertyFiles(folders);
        this.clock = clock;
    }

    /** Which versions of Minecraft a kind of server can run, newest first. */
    List<String> versions(ServerKind kind) {
        List<String> all = releases.versions();
        if (kind == ServerKind.VANILLA) {
            return all;
        }
        Set<String> possible = software.get(kind).versions();
        return all.stream().filter(possible::contains).toList();
    }

    /** Downloads whatever is missing. Nothing is newer afterwards than it was before. */
    void complete(Server server, IntConsumer progress) {
        if (!isComplete(server)) {
            Exchange exchange = new Exchange();
            Runnable note = bringUpToDate(server, exchange);
            exchange.carryOut(folders, server.id(), clock, progress);
            note.run();
        }
    }

    private boolean isComplete(Server server) {
        if (server.kind() == ServerKind.VANILLA) {
            return folders.contains(server.id(), server.kind().program());
        }
        List<String> needed = listed(server.id(), FILES);
        return !needed.isEmpty() && needed.stream().allMatch(path -> folders.contains(server.id(), path));
    }

    /** Which build of the software the server has. Always empty for the normal game, and until its first start. */
    public Optional<String> build(ServerId server) {
        return Optional.ofNullable(files.read(server, NOTES).getProperty(BUILD));
    }

    /** The newest build, if the server has another one. */
    public Optional<String> newerBuild(Server server) {
        Optional<String> now = build(server.id());
        return now.isEmpty()
                ? Optional.empty()
                : Optional.of(software.get(server.kind()).newest(server.version()).name())
                        .filter(newest -> !newest.equals(now.get()));
    }

    /**
     * Adds everything to an exchange that the newest build needs.
     *
     * @return notes that the server has this build now. Has to be called right after the exchange
     */
    public Runnable bringUpToDate(Server server, Exchange exchange) {
        ServerProgram minecraft = releases.program(server.version());
        if (server.kind() == ServerKind.VANILLA) {
            exchange.put(server.kind().program(), minecraft.sha1(), minecraft.size(), () -> releases.download(minecraft));
            return () -> {
            };
        }
        ServerSoftware source = software.get(server.kind());
        Build build = source.newest(server.version());
        if (!folders.contains(server.id(), build.minecraft())) {
            exchange.put(build.minecraft(), minecraft.sha1(), minecraft.size(), () -> releases.download(minecraft));
        }
        build.parts().forEach(part ->
                exchange.put(part.path(), part.checksum(), part.size(), () -> source.download(part)));
        listed(server.id(), FILES).stream().filter(path -> !path.equals(build.minecraft())).forEach(exchange::remove);
        return () -> note(server.id(), build);
    }

    private void note(ServerId server, Build build) {
        Properties notes = new Properties();
        notes.setProperty(BUILD, build.name());
        notes.setProperty(FILES, Stream.concat(Stream.of(build.minecraft()), build.parts().stream().map(Part::path))
                .collect(Collectors.joining(SEPARATOR)));
        notes.setProperty(ARGUMENTS, String.join(SEPARATOR, build.arguments()));
        files.write(server, NOTES, notes);
    }

    /** What Java has to be told to run the server. */
    List<String> arguments(Server server) {
        return JavaChoice.arguments(server, listed(server.id(), ARGUMENTS));
    }

    private List<String> listed(ServerId server, String name) {
        return files.read(server, NOTES).getProperty(name, "").lines().toList();
    }
}
