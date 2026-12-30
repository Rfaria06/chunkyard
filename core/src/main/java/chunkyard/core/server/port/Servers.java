package chunkyard.core.server.port;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import chunkyard.core.account.AccountId;
import chunkyard.core.server.Archived;
import chunkyard.core.server.JoinKey;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;

public interface Servers {

    /** Oldest first, without the ones in the archive. */
    List<Server> all();

    /** The one that was archived last comes first. */
    List<Archived> archived();

    /** Whoever creates a server accepts Minecraft's licence terms with it, so both are recorded. */
    void add(Server server, AccountId createdBy, Instant licenceAcceptedAt);

    /** Adds a server that is in the archive already, because Chunkyard has found it in the backups. */
    void addToArchive(Server server, AccountId createdBy, Instant licenceAcceptedAt);

    /** @param by the name of the person who wanted it */
    void archive(ServerId id, Instant at, Optional<String> by);

    /** @param port where friends reach it from now on, as somebody else may have its old one */
    void bringBack(ServerId id, int port);

    /** Nothing about the server is left afterwards. */
    void remove(ServerId id);

    void setWanted(ServerId id, boolean wanted);

    void setDaring(ServerId id, boolean daring);

    void setPort(ServerId id, int port);

    void setName(ServerId id, String name);

    void setJoinKey(ServerId id, JoinKey key);

    void setMemory(ServerId id, int memory);

    void setVersion(ServerId id, ServerKind kind, String version, int java);

    /** @param all how long somebody has played until then, all in all */
    void setPlayed(ServerId id, Instant last, Duration all);
}
