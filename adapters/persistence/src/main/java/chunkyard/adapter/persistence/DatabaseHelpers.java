package chunkyard.adapter.persistence;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import chunkyard.core.account.AccountId;
import chunkyard.core.account.port.Helpers;
import chunkyard.core.server.ServerId;

@ApplicationScoped
class DatabaseHelpers implements Helpers {

    private final EntityManager entityManager;

    DatabaseHelpers(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public Map<AccountId, Set<ServerId>> all() {
        return entityManager.createQuery("from HelperEntity", HelperEntity.class).getResultStream()
                .collect(Collectors.groupingBy(helper -> new AccountId(helper.accountId),
                        Collectors.mapping(helper -> new ServerId(helper.serverId), Collectors.toSet())));
    }

    @Override
    @Transactional
    public void set(AccountId account, Set<ServerId> servers) {
        entityManager.createStatement("delete HelperEntity where accountId = :account")
                .setParameter("account", account.value())
                .execute();
        for (ServerId server : servers) {
            HelperEntity helper = new HelperEntity();
            helper.accountId = account.value();
            helper.serverId = server.value();
            entityManager.persist(helper);
        }
    }
}
