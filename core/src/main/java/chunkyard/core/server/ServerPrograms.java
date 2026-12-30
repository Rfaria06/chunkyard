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
import chunkyard.core.server.port.ServerFolders.ServerFile;
import chunkyard.core.server.port.ServerSoftware;
import chunkyard.core.server.port.ServerSoftware.Build;
import chunkyard.core.server.port.ServerSoftware.Installer;
import chunkyard.core.server.port.ServerSoftware.Part;

/**
 * The programs in the folder of every server: Minecraft, and what makes it take plugins or mods. What is there is noted
 * in the folder as well, so that it is still right after going back to a backup.
 */
public final class ServerPrograms {

    public static final String NOTES = "chunkyard-software.properties";
    public static final String MINECRAFT = "minecraft";
    private static final String BUILD = "build";
    private static final String FILES = "files";
    private static final String ARGUMENTS = "arguments";
    private static final String PROGRAM = "program";
    /** Which version of a modpack wants this build. Then no other one takes its place. */
    private static final String MODPACK = "modpack";
    /** What Java has to be told to run an installer, as long as it has not done its work. */
    private static final String INSTALLER = "installer";
    private static final String SIGN = "installer-sign";
    private static final String STEPS = "installer-steps";
    private static final String LEFT_OVERS = "installer-left-overs";
    private static final String SEPARATOR = "\n";
    private static final String MINECRAFT_PROGRAM = "server.jar";
    /** Where Minecraft unpacks itself, once for every version. */
    private static final String UNPACKED = "versions/";
    /** Where installers put what they make. */
    private static final String LIBRARIES = "libraries/";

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

    /**
     * What a kind of server can run in addition if nobody minds that Minecraft or its software is not finished yet, newest
     * first.
     */
    List<String> unfinished(ServerKind kind) {
        List<String> minecraft = releases.unfinished().stream().filter(MinecraftVersion::isKnown).toList();
        if (kind == ServerKind.VANILLA) {
            return minecraft;
        }
        Set<String> finished = software.get(kind).versions();
        Set<String> others = software.get(kind).unfinished();
        return Stream.concat(minecraft.stream().filter(version -> finished.contains(version) || others.contains(version)),
                releases.versions().stream().filter(others::contains)).toList();
    }

    /** Every version of Minecraft that came after the one the server has, newest first. */
    public List<String> newerThan(Server server) {
        MinecraftVersion now = new MinecraftVersion(server.version());
        List<String> finished = releases.versions();
        // What takes plugins or mods is never made for some of the others, so there would be nothing to wait for.
        List<String> unfinished = !server.daring() ? List.of()
                : unfinished(server.kind()).stream().filter(version -> !finished.contains(version)).toList();
        return Stream.concat(unfinished.stream(), finished.stream().filter(MinecraftVersion::isFinished))
                .filter(version -> !now.isAtLeast(version))
                .toList();
    }

    /** Whether the server could run a version, for which its software has to be ready as well. */
    public boolean canRun(Server server, String version) {
        return isFinished(server.kind(), version) || server.daring() && unfinished(server.kind()).contains(version);
    }

    /** Whether the makers of Minecraft and of the software for this kind of server call it finished. */
    public boolean isFinished(ServerKind kind, String version) {
        return versions(kind).contains(version);
    }

    /** The Java that a version of Minecraft runs on here. */
    public int java(String version) {
        return JavaChoice.atLeast(releases.program(version).java());
    }

    /** How much there is to download for a server, in bytes. */
    public long size(Server server) {
        long minecraft = releases.program(server.version()).size();
        return server.kind() == ServerKind.VANILLA ? minecraft : minecraft
                + software.get(server.kind()).newest(server.version()).parts().stream().mapToLong(Part::size).sum();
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
        // Nobody wrote it down in the beginning, when a server always kept its version.
        if (noted(server.id(), MINECRAFT).filter(version -> !version.equals(server.version())).isPresent()) {
            return false;
        }
        if (server.kind() == ServerKind.VANILLA) {
            return folders.contains(server.id(), MINECRAFT_PROGRAM);
        }
        List<String> needed = listed(server.id(), FILES);
        return !needed.isEmpty() && needed.stream().allMatch(path -> folders.contains(server.id(), path));
    }

    /** Which build of the software the server has. Always empty for the normal game, and until its first start. */
    public Optional<String> build(ServerId server) {
        return noted(server, BUILD);
    }

    private Optional<String> noted(ServerId server, String name) {
        return Optional.ofNullable(files.read(server, NOTES).getProperty(name));
    }

    /** Which version of its modpack the server has, if that decides about its software. */
    public Optional<String> modpack(ServerId server) {
        return noted(server, MODPACK);
    }

    /** The server with the version that its folder has, which can be another one than somebody remembers. */
    public Server asItIs(Server server) {
        return noted(server.id(), MINECRAFT).filter(version -> !version.equals(server.version()))
                .map(version -> server.madeOf(server.kind(), version, java(version)))
                .orElse(server);
    }

    /** The newest build, if the server has another one. A modpack brings along the one that it was made with. */
    public Optional<String> newerBuild(Server server) {
        Optional<String> now = build(server.id());
        return now.isEmpty() || modpack(server.id()).isPresent()
                ? Optional.empty()
                : Optional.of(software.get(server.kind()).newest(server.version()).name())
                        .filter(newest -> !newest.equals(now.get()));
    }

    /**
     * Adds everything to an exchange that the newest build for the server's version needs, which can be another version
     * than the one that is there.
     *
     * @return notes that the server has this build now. Has to be called right after the exchange
     */
    public Runnable bringUpToDate(Server server, Exchange exchange) {
        Optional<String> modpack = modpack(server.id());
        Optional<String> build = modpack.isPresent() ? build(server.id()) : Optional.empty();
        return bringTo(server, build, modpack, exchange);
    }

    /**
     * The same for the build that a modpack wants.
     *
     * @param modpack which version of it
     */
    public Runnable bringTo(Server server, String build, String modpack, Exchange exchange) {
        return bringTo(server, Optional.of(build), Optional.of(modpack), exchange);
    }

    /** @param name of the build. Empty for the newest */
    private Runnable bringTo(Server server, Optional<String> name, Optional<String> modpack, Exchange exchange) {
        ServerProgram minecraft = releases.program(server.version());
        folders.files(server.id()).stream()
                .map(ServerFile::path)
                .filter(path -> path.startsWith(UNPACKED) && !path.startsWith(UNPACKED + server.version() + "/"))
                .forEach(exchange::remove);
        if (server.kind() == ServerKind.VANILLA) {
            exchange.put(MINECRAFT_PROGRAM, minecraft.sha1(), minecraft.size(), () -> releases.download(minecraft));
            return () -> note(server, Optional.empty(), Optional.empty());
        }
        ServerSoftware source = software.get(server.kind());
        Build build = name.map(wanted -> source.build(server.version(), wanted))
                .orElseGet(() -> source.newest(server.version()));
        boolean sameVersion = noted(server.id(), MINECRAFT).filter(server.version()::equals).isPresent();
        if (!sameVersion || !folders.contains(server.id(), build.minecraft())) {
            exchange.put(build.minecraft(), minecraft.sha1(), minecraft.size(), () -> releases.download(minecraft));
        }
        Stream.concat(build.parts().stream(), build.installer().map(Installer::part).stream()).forEach(part ->
                exchange.put(part.path(), part.checksum(), part.size(), () -> source.download(part)));
        listed(server.id(), FILES).stream().filter(path -> !path.equals(build.minecraft())).forEach(exchange::remove);
        return () -> note(server, Optional.of(build), modpack);
    }

    /** @param software empty for the normal game */
    private void note(Server server, Optional<Build> software, Optional<String> modpack) {
        Properties notes = new Properties();
        modpack.ifPresent(number -> notes.setProperty(MODPACK, number));
        notes.setProperty(MINECRAFT, server.version());
        software.ifPresent(build -> {
            notes.setProperty(BUILD, build.name());
            notes.setProperty(FILES, Stream.of(Stream.of(build.minecraft()), build.parts().stream().map(Part::path),
                    build.installer().map(Installer::part).map(Part::path).stream())
                    .flatMap(paths -> paths).collect(Collectors.joining(SEPARATOR)));
            notes.setProperty(ARGUMENTS, String.join(SEPARATOR, build.arguments()));
            build.installer().ifPresent(installer -> {
                notes.setProperty(PROGRAM, String.join(SEPARATOR, installer.program()));
                notes.setProperty(INSTALLER, String.join(SEPARATOR, installer.arguments()));
                notes.setProperty(SIGN, installer.sign());
                notes.setProperty(STEPS, String.valueOf(installer.steps()));
                notes.setProperty(LEFT_OVERS, String.join(SEPARATOR, installer.leftOvers()));
            });
        });
        files.write(server.id(), NOTES, notes);
    }

    /** What still has to run once before the server can. */
    Optional<Installation> installation(Server server) {
        return noted(server.id(), INSTALLER).map(arguments -> new Installation(arguments.lines().toList(),
                noted(server.id(), SIGN).orElse(""), noted(server.id(), STEPS).map(Integer::parseInt).orElse(1)));
    }

    /** See {@link Installer}. */
    record Installation(List<String> arguments, String sign, int steps) {
    }

    /** The installer has done its work. What it made belongs to this build and goes together with it. */
    void installed(Server server) {
        Properties notes = files.read(server.id(), NOTES);
        listed(server.id(), LEFT_OVERS).forEach(path -> folders.delete(server.id(), path));
        List<String> named = Stream.of(FILES, PROGRAM).flatMap(list -> listed(server.id(), list).stream()).toList();
        notes.setProperty(FILES, folders.files(server.id()).stream()
                .map(ServerFile::path)
                .filter(path -> path.startsWith(LIBRARIES) || named.contains(path))
                .collect(Collectors.joining(SEPARATOR)));
        List.of(INSTALLER, SIGN, STEPS, LEFT_OVERS).forEach(notes::remove);
        files.write(server.id(), NOTES, notes);
    }

    /** What Java has to be told to run the server. */
    List<String> arguments(Server server) {
        List<String> program = listed(server.id(), PROGRAM);
        return JavaChoice.arguments(server, listed(server.id(), ARGUMENTS),
                program.isEmpty() ? List.of("-jar", server.kind().program().orElse(MINECRAFT_PROGRAM)) : program);
    }

    private List<String> listed(ServerId server, String name) {
        return files.read(server, NOTES).getProperty(name, "").lines().toList();
    }
}
