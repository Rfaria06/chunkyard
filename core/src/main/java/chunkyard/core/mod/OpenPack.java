package chunkyard.core.mod;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.mod.port.PackFormat;
import chunkyard.core.server.JoinKey;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerKind;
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
    private final PackFormat format;

    public OpenPack(ServerFleet fleet, ModShelf shelf, ServerPrograms programs, ServerFolders folders, PackFormat format) {
        this.fleet = fleet;
        this.shelf = shelf;
        this.programs = programs;
        this.folders = folders;
        this.format = format;
    }

    /** Empty if the normal game is all that friends can use. */
    public Optional<PackContent> look(JoinKey key) {
        Server server = server(key);
        List<Mod> mods = modsForFriends(server);
        if (mods.isEmpty() || programs.build(server.id()).isEmpty()) {
            return Optional.empty();
        }
        Set<Mod> needed = ModPlan.neededByFriends(mods);
        return Optional.of(new PackContent(mods.stream().filter(needed::contains).map(Mod::name).toList(),
                mods.stream().filter(mod -> !needed.contains(mod)).map(Mod::name).toList(),
                mods.stream().map(Mod::modified).max(Instant::compareTo).orElseThrow()));
    }

    /**
     * @param needed  the names of the mods without which nobody can join
     * @param extras  the names of those that make it nicer
     * @param changed when the last of them arrived, so that friends know whether theirs is older
     */
    public record PackContent(List<String> needed, List<String> extras, Instant changed) {
    }

    /** @param address what friends type into Minecraft */
    public void write(JoinKey key, String address, OutputStream out) throws IOException {
        Server server = server(key);
        List<Mod> mods = modsForFriends(server);
        Set<Mod> needed = ModPlan.neededByFriends(mods);
        String build = programs.build(server.id()).orElseThrow(() -> new ChunkyardException(ErrorCode.MOD_NOT_FOUND));
        format.write(new Pack(server.name(), server.version(), server.kind(), build, address, mods.stream()
                .map(mod -> new Pack.Part(mod, needed.contains(mod), () -> content(server, mod)))
                .toList()), out);
    }

    private InputStream content(Server server, Mod mod) {
        return folders.open(server.id(), ModShelf.pathOf(server, mod))
                .orElseThrow(() -> new ChunkyardException(ErrorCode.MOD_NOT_FOUND));
    }

    /** Friends of a server with plugins play the normal game, so there is nothing to pack. */
    private List<Mod> modsForFriends(Server server) {
        return !server.kind().changesTheGameOfFriends() ? List.of() : shelf.installed(server).stream()
                .filter(Mod::on)
                .filter(mod -> mod.friends() != Friends.NOTHING)
                .toList();
    }

    private Server server(JoinKey key) {
        return fleet.all().stream()
                .map(ServerNow::server)
                .filter(server -> server.joinKey().equals(key))
                .findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.JOIN_LINK_UNKNOWN));
    }
}
