package chunkyard.core.mod;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.mod.port.ModpackCatalog;
import chunkyard.core.mod.port.PackFormat;
import chunkyard.core.server.JoinKey;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.ServerPrograms;
import chunkyard.core.server.port.ServerFolders;

/** For friends who only have the link: which mods they need, and all of them in one file. */
@UseCase
public final class OpenPack {

    private final ServerFleet fleet;
    private final ModShelf shelf;
    private final ServerPrograms programs;
    private final ServerFolders folders;
    private final ModpackCatalogs catalogs;
    private final PackFormat format;

    public OpenPack(ServerFleet fleet, ModShelf shelf, ServerPrograms programs, ServerFolders folders,
            ModpackCatalogs catalogs, PackFormat format) {
        this.fleet = fleet;
        this.shelf = shelf;
        this.programs = programs;
        this.folders = folders;
        this.catalogs = catalogs;
        this.format = format;
    }

    /** Empty if the normal game is all that friends can use. */
    public Optional<PackContent> look(JoinKey key) {
        Server server = server(key);
        Optional<Modpack> modpack = shelf.modpack(server.id());
        List<Mod> mods = modsForFriends(server);
        if (modpack.isEmpty() && mods.isEmpty() || programs.build(server.id()).isEmpty()) {
            return Optional.empty();
        }
        Set<Mod> needed = ModPlan.neededByFriends(mods);
        return Optional.of(new PackContent(mods.stream().filter(needed::contains).map(Mod::name).toList(),
                mods.stream().filter(mod -> !needed.contains(mod)).map(Mod::name).toList(),
                mods.stream().map(Mod::modified).max(Comparator.naturalOrder()),
                modpack.map(pack -> new ModpackForFriends(pack.source(), pack.project(), pack.release(), pack.name(),
                        pack.number(), pack.page(), mods.isEmpty() && without(server).isEmpty()))));
    }

    /**
     * @param needed  the names of the mods without which nobody can join. With a modpack, only those that somebody has added
     * @param extras  the names of those that make it nicer
     * @param changed when the last of them arrived, so that friends know whether theirs is older
     * @param modpack what the server is made from
     */
    public record PackContent(List<String> needed, List<String> extras, Optional<Instant> changed,
            Optional<ModpackForFriends> modpack) {
    }

    /**
     * @param release which version of it friends need
     * @param page    where they get it
     * @param whole   whether that is everything they need, because nobody has added or turned off any mod
     */
    public record ModpackForFriends(Source source, String project, String release, String name, String number, String page,
            boolean whole) {
    }

    /** @param address what friends type into Minecraft */
    public void write(JoinKey key, String address, OutputStream out) throws IOException {
        Server server = server(key);
        List<Mod> mods = modsForFriends(server);
        Set<Mod> needed = ModPlan.neededByFriends(mods);
        String build = programs.build(server.id()).orElseThrow(() -> new ChunkyardException(ErrorCode.MOD_NOT_FOUND));
        format.write(new Pack(server.name(), server.version(), server.kind(), build, address, mods.stream()
                .map(mod -> new Pack.Part(mod, needed.contains(mod), () -> content(server, mod)))
                .toList(), shelf.modpack(server.id()).map(modpack -> base(server, modpack))), out);
    }

    private Pack.Base base(Server server, Modpack modpack) {
        ModpackCatalog catalog = catalogs.of(modpack.source());
        ModpackRelease release = catalogs.release(modpack.source(), modpack.project(), modpack.release());
        return new Pack.Base(() -> catalog.download(release), without(server));
    }

    private InputStream content(Server server, Mod mod) {
        return folders.open(server.id(), ModShelf.pathOf(server, mod))
                .orElseThrow(() -> new ChunkyardException(ErrorCode.MOD_NOT_FOUND));
    }

    /**
     * Friends of a server with plugins play the normal game, so there is nothing to pack. With a modpack, they get everything
     * that belongs to it anyway.
     */
    private List<Mod> modsForFriends(Server server) {
        return !server.kind().changesTheGameOfFriends() ? List.of() : shelf.installed(server).stream()
                .filter(mod -> mod.on() && !mod.packed())
                .filter(mod -> mod.friends() != Friends.NOTHING)
                .toList();
    }

    /** With something that the server does not know, friends could not join. */
    private Set<String> without(Server server) {
        Set<String> leftOut = shelf.modpack(server.id()).map(Modpack::leftOut).orElse(List.of()).stream()
                .map(Mod::file).collect(Collectors.toSet());
        return shelf.installed(server).stream()
                .filter(mod -> mod.packed() && !mod.on() && mod.friends() == Friends.NEED_IT)
                // Only a player has a use for these.
                .filter(mod -> !leftOut.contains(mod.file()))
                .map(mod -> ModShelf.pathOf(server, mod.on(true)))
                .collect(Collectors.toSet());
    }

    private Server server(JoinKey key) {
        return fleet.all().stream()
                .map(ServerNow::server)
                .filter(server -> server.joinKey().equals(key))
                .findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.JOIN_LINK_UNKNOWN));
    }
}
