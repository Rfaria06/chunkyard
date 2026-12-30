package chunkyard.core.account.port;

import java.util.Map;
import java.util.Set;

import chunkyard.core.account.AccountId;
import chunkyard.core.server.ServerId;

/** Who may look after which servers without being an admin. */
public interface Helpers {

    Map<AccountId, Set<ServerId>> all();

    /** Takes the place of all servers that they had before. */
    void set(AccountId account, Set<ServerId> servers);
}
