package chunkyard.core.server;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import chunkyard.core.account.AccountId;
import chunkyard.core.server.port.Servers;

public final class InMemoryServers implements Servers {

    private final Map<ServerId, Server> byId = new LinkedHashMap<>();
    final List<String> licences = new ArrayList<>();

    @Override
    public synchronized List<Server> all() {
        return List.copyOf(byId.values());
    }

    @Override
    public synchronized void add(Server server, AccountId createdBy, Instant licenceAcceptedAt) {
        byId.put(server.id(), server);
        licences.add(createdBy + " at " + licenceAcceptedAt);
    }

    @Override
    public void setWanted(ServerId id, boolean wanted) {
        change(id, server -> server.wanted(wanted));
    }

    @Override
    public void setPort(ServerId id, int port) {
        change(id, server -> server.onPort(port));
    }

    @Override
    public void setName(ServerId id, String name) {
        change(id, server -> server.named(name));
    }

    @Override
    public void setMemory(ServerId id, int memory) {
        change(id, server -> server.withMemory(memory));
    }

    @Override
    public void setLastPlayed(ServerId id, Instant time) {
        change(id, server -> server.playedAt(time));
    }

    private synchronized void change(ServerId id, UnaryOperator<Server> change) {
        byId.computeIfPresent(id, (same, server) -> change.apply(server));
    }
}
