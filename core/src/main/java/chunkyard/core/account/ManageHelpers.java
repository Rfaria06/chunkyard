package chunkyard.core.account;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.port.Accounts;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;

/**
 * Lets friends look after servers: start, stop and restart them, use their console and decide who can join. They sign in with
 * the same provider as the admins, and only show up here once they have done that.
 */
@UseCase
public final class ManageHelpers {

    private final Accounts accounts;
    private final AccessBook access;
    private final ServerFleet fleet;
    private final Diary diary;

    public ManageHelpers(Accounts accounts, AccessBook access, ServerFleet fleet, Diary diary) {
        this.accounts = accounts;
        this.access = access;
        this.fleet = fleet;
        this.diary = diary;
    }

    /** Everybody who has signed in at least once, by name. */
    public List<Helper> list(Actor actor) {
        actor.requireAdmin();
        return accounts.all().stream().map(account -> new Helper(account, access.of(account.id()))).toList();
    }

    /**
     * Takes effect at once, also for somebody who has Chunkyard open.
     *
     * @param servers every server that they can help on from now on
     */
    public List<Helper> set(Actor actor, AccountId id, Set<ServerId> servers) {
        actor.requireAdmin();
        Account account = accounts.all().stream().filter(known -> known.id().equals(id)).findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.PERSON_NOT_FOUND));
        // Also makes sure that all of them exist. The ones in the archive wait there with their helpers.
        servers.forEach(fleet::now);
        Set<ServerId> before = access.of(id);
        Set<ServerId> after = new HashSet<>(servers);
        before.stream().filter(server -> !fleet.has(server)).forEach(after::add);
        access.set(id, after);
        servers.stream().filter(server -> !before.contains(server)).forEach(server ->
                diary.note(actor, fleet.now(server).server(), What.HELPER_ADDED, account.name(), id.value()));
        before.stream().filter(server -> !after.contains(server)).forEach(server ->
                diary.note(actor, fleet.now(server).server(), What.HELPER_REMOVED, account.name(), id.value()));
        return list(actor);
    }
}
