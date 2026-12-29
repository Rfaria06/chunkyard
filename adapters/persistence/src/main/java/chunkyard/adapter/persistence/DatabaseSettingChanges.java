package chunkyard.adapter.persistence;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import chunkyard.core.server.ServerId;
import chunkyard.core.setting.SettingChange;
import chunkyard.core.setting.port.SettingChanges;

@ApplicationScoped
class DatabaseSettingChanges implements SettingChanges {

    private final EntityManager entityManager;

    DatabaseSettingChanges(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public void add(ServerId server, SettingChange change) {
        SettingChangeEntity entity = new SettingChangeEntity();
        entity.id = UUID.randomUUID();
        entity.serverId = server.value();
        entity.changedAt = change.at();
        entity.changedBy = change.by();
        entity.setting = change.setting();
        entity.before = change.before();
        entity.after = change.after();
        entityManager.persist(entity);
    }

    @Override
    @Transactional
    public List<SettingChange> of(ServerId server, int most) {
        return entityManager
                .createQuery("from SettingChangeEntity where serverId = :server order by changedAt desc",
                        SettingChangeEntity.class)
                .setParameter("server", server.value())
                .setMaxResults(most)
                .getResultStream()
                .map(SettingChangeEntity::toChange)
                .toList();
    }
}
