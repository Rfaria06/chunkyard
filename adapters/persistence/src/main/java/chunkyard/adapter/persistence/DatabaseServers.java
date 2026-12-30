package chunkyard.adapter.persistence;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import chunkyard.core.account.AccountId;
import chunkyard.core.server.Archived;
import chunkyard.core.server.JoinKey;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.port.Servers;

@ApplicationScoped
class DatabaseServers implements Servers {

    private final EntityManager entityManager;

    DatabaseServers(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public List<Server> all() {
        return entityManager
                .createQuery("from ServerEntity server join fetch server.createdBy where server.archivedAt is null "
                        + "order by server.licenceAcceptedAt", ServerEntity.class)
                .getResultStream()
                .map(ServerEntity::toServer)
                .toList();
    }

    @Override
    @Transactional
    public List<Archived> archived() {
        return entityManager
                .createQuery("from ServerEntity server join fetch server.createdBy where server.archivedAt is not null "
                        + "order by server.archivedAt desc", ServerEntity.class)
                .getResultStream()
                .map(ServerEntity::toArchived)
                .toList();
    }

    @Override
    @Transactional
    public void add(Server server, AccountId createdBy, Instant licenceAcceptedAt) {
        entityManager.persist(describe(server, createdBy, licenceAcceptedAt));
    }

    @Override
    @Transactional
    public void addToArchive(Server server, AccountId createdBy, Instant licenceAcceptedAt) {
        ServerEntity entity = describe(server, createdBy, licenceAcceptedAt);
        entity.archivedAt = licenceAcceptedAt;
        entityManager.persist(entity);
    }

    private ServerEntity describe(Server server, AccountId createdBy, Instant licenceAcceptedAt) {
        ServerEntity entity = new ServerEntity();
        entity.id = server.id().value();
        entity.name = server.name();
        entity.picture = server.picture();
        entity.kind = server.kind();
        entity.version = server.version();
        entity.java = server.java();
        entity.memory = server.memory();
        entity.port = server.port();
        entity.joinKey = server.joinKey().value();
        entity.wanted = server.wanted();
        entity.daring = server.daring();
        entity.lastPlayed = server.lastPlayed().orElse(null);
        entity.playedMillis = server.played().toMillis();
        entity.createdBy = entityManager.getReference(AccountEntity.class, createdBy.value());
        entity.licenceAcceptedAt = licenceAcceptedAt;
        return entity;
    }

    @Override
    @Transactional
    public void archive(ServerId id, Instant at, Optional<String> by) {
        entityManager.createStatement(
                "update ServerEntity set archivedAt = :at, archivedBy = :by, wanted = false where id = :id")
                .setParameter("at", at)
                .setParameter("by", by.orElse(null))
                .setParameter("id", id.value())
                .execute();
    }

    @Override
    @Transactional
    public void bringBack(ServerId id, int port) {
        entityManager.createStatement(
                "update ServerEntity set archivedAt = null, archivedBy = null, wanted = false, port = :port where id = :id")
                .setParameter("port", port)
                .setParameter("id", id.value())
                .execute();
    }

    @Override
    @Transactional
    public void remove(ServerId id) {
        entityManager.createStatement("delete ServerEntity where id = :id").setParameter("id", id.value()).execute();
    }

    @Override
    @Transactional
    public void setJoinKey(ServerId id, JoinKey key) {
        entityManager.createStatement("update ServerEntity set joinKey = :key where id = :id")
                .setParameter("key", key.value())
                .setParameter("id", id.value())
                .execute();
    }

    @Override
    @Transactional
    public void setWanted(ServerId id, boolean wanted) {
        entityManager.createStatement("update ServerEntity set wanted = :wanted where id = :id")
                .setParameter("wanted", wanted)
                .setParameter("id", id.value())
                .execute();
    }

    @Override
    @Transactional
    public void setDaring(ServerId id, boolean daring) {
        entityManager.createStatement("update ServerEntity set daring = :daring where id = :id")
                .setParameter("daring", daring)
                .setParameter("id", id.value())
                .execute();
    }

    @Override
    @Transactional
    public void setPort(ServerId id, int port) {
        entityManager.createStatement("update ServerEntity set port = :port where id = :id")
                .setParameter("port", port)
                .setParameter("id", id.value())
                .execute();
    }

    @Override
    @Transactional
    public void setName(ServerId id, String name) {
        entityManager.createStatement("update ServerEntity set name = :name where id = :id")
                .setParameter("name", name)
                .setParameter("id", id.value())
                .execute();
    }

    @Override
    @Transactional
    public void setMemory(ServerId id, int memory) {
        entityManager.createStatement("update ServerEntity set memory = :memory where id = :id")
                .setParameter("memory", memory)
                .setParameter("id", id.value())
                .execute();
    }

    @Override
    @Transactional
    public void setVersion(ServerId id, ServerKind kind, String version, int java) {
        entityManager.createStatement(
                "update ServerEntity set kind = :kind, version = :version, java = :java where id = :id")
                .setParameter("kind", kind)
                .setParameter("version", version)
                .setParameter("java", java)
                .setParameter("id", id.value())
                .execute();
    }

    @Override
    @Transactional
    public void setPlayed(ServerId id, Instant last, Duration all) {
        entityManager.createStatement("update ServerEntity set lastPlayed = :last, playedMillis = :all where id = :id")
                .setParameter("last", last)
                .setParameter("all", all.toMillis())
                .setParameter("id", id.value())
                .execute();
    }
}
