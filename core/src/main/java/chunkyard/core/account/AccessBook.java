package chunkyard.core.account;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.stream.Collectors;

import chunkyard.core.account.port.Helpers;
import chunkyard.core.server.ServerId;

/**
 * Who may look after which servers. All of it is kept in memory as well, because it matters for every request and for every
 * piece of news that somebody gets. It checks no permissions, so it is only for the use cases.
 */
public final class AccessBook {

    private final Helpers helpers;
    private final Set<Runnable> watchers = new CopyOnWriteArraySet<>();
    /** Null until it was read. It never changes itself, so that nobody who asks has to wait for somebody who writes. */
    private volatile Map<AccountId, Set<ServerId>> known;

    public AccessBook(Helpers helpers) {
        this.helpers = helpers;
    }

    public Set<ServerId> of(AccountId account) {
        return known().getOrDefault(account, Set.of());
    }

    void set(AccountId account, Set<ServerId> servers) {
        synchronized (this) {
            helpers.set(account, servers);
            Map<AccountId, Set<ServerId>> next = new HashMap<>(known());
            next.put(account, Set.copyOf(servers));
            known = Map.copyOf(next);
        }
        watchers.forEach(Runnable::run);
    }

    /** The server is gone, so nobody helps on it anymore. */
    public void forget(ServerId server) {
        synchronized (this) {
            known = known().entrySet().stream().collect(Collectors.toUnmodifiableMap(Map.Entry::getKey,
                    entry -> entry.getValue().stream().filter(one -> !one.equals(server))
                            .collect(Collectors.toUnmodifiableSet())));
        }
        watchers.forEach(Runnable::run);
    }

    private Map<AccountId, Set<ServerId>> known() {
        if (known == null) {
            synchronized (this) {
                if (known == null) {
                    known = Map.copyOf(helpers.all());
                }
            }
        }
        return known;
    }

    /**
     * @param watcher runs whenever somebody can do more or less than before
     * @return ends the watching
     */
    public Runnable watch(Runnable watcher) {
        watchers.add(watcher);
        return () -> watchers.remove(watcher);
    }
}
