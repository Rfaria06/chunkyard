package chunkyard.core.server.port;

import java.util.UUID;

import chunkyard.core.server.MinecraftVersion;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;

/**
 * Minecraft's own way for programs to change a running server. It can do more than the console, but older versions do
 * not have it. Every method can throw a {@link chunkyard.core.ChunkyardException} with {@code SERVER_NOT_ANSWERING}.
 */
public interface ServerControl {

    /** Where a server listens for it. Nobody outside of the server itself can reach this port. */
    int PORT = 25585;

    static boolean isIn(Server server) {
        return new MinecraftVersion(server.version()).isAtLeast("1.21.9");
    }

    /**
     * Changes something that is otherwise read from server.properties, and the server writes it into that file.
     *
     * @param value a number, a boolean or a text, whichever the setting takes
     */
    void change(Access server, String setting, Object value);

    /** @param level 1 to 4, as in Minecraft */
    void makeOperator(Access server, UUID player, String name, int level);

    void removeOperator(Access server, UUID player, String name);

    /** @param secret what the server was told to ask for when it started */
    record Access(ServerId server, String secret) {
    }
}
