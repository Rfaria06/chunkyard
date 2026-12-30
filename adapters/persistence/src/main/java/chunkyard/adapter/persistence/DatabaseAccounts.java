package chunkyard.adapter.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import chunkyard.core.account.Account;
import chunkyard.core.account.AccountId;
import chunkyard.core.account.port.Accounts;

@ApplicationScoped
class DatabaseAccounts implements Accounts {

    private final EntityManager entityManager;

    DatabaseAccounts(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public Optional<Account> find(String issuer, String subject) {
        return entityManager
                .createQuery("from AccountEntity where issuer = :issuer and subject = :subject", AccountEntity.class)
                .setParameter("issuer", issuer)
                .setParameter("subject", subject)
                .getResultStream()
                .findFirst()
                .map(AccountEntity::toAccount);
    }

    @Override
    @Transactional
    public List<Account> all() {
        return entityManager.createQuery("from AccountEntity order by lower(name)", AccountEntity.class)
                .getResultStream()
                .map(AccountEntity::toAccount)
                .toList();
    }

    @Override
    @Transactional
    public Account remember(String issuer, String subject, String name, boolean admin, Instant seenAt) {
        Object id = entityManager
                .createNativeQuery("""
                        insert into account (issuer, subject, name, admin, first_seen, last_seen)
                        values (:issuer, :subject, :name, :admin, :seenAt, :seenAt)
                        on conflict (issuer, subject)
                            do update set name = excluded.name, admin = excluded.admin,
                                          last_seen = excluded.last_seen
                        returning id
                        """, UUID.class)
                .setParameter("issuer", issuer)
                .setParameter("subject", subject)
                .setParameter("name", name)
                .setParameter("admin", admin)
                .setParameter("seenAt", seenAt)
                .getSingleResult();
        return new Account(new AccountId((UUID) id), issuer, subject, name, admin, seenAt);
    }
}
