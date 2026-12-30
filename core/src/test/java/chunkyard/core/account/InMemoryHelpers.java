package chunkyard.core.account;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import chunkyard.core.account.port.Helpers;
import chunkyard.core.server.ServerId;

public final class InMemoryHelpers implements Helpers {

    public final Map<AccountId, Set<ServerId>> servers = new ConcurrentHashMap<>();

    @Override
    public Map<AccountId, Set<ServerId>> all() {
        return servers;
    }

    @Override
    public void set(AccountId account, Set<ServerId> all) {
        servers.put(account, all);
    }
}
