package chunkyard.core.server.port;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import chunkyard.core.account.AccountId;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;

public interface Servers {

    /** Oldest first. */
    List<Server> all();

    /** Whoever creates a server accepts Minecraft's licence terms with it, so both are recorded. */
    void add(Server server, AccountId createdBy, Instant licenceAcceptedAt);

    void setWanted(ServerId id, boolean wanted);

    void setPort(ServerId id, int port);

    void setName(ServerId id, String name);

    void setMemory(ServerId id, int memory);

    void setVersion(ServerId id, ServerKind kind, String version, int java);

    /** @param all how long somebody has played until then, all in all */
    void setPlayed(ServerId id, Instant last, Duration all);
}
