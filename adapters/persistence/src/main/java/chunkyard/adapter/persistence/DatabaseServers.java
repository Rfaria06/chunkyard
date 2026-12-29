package chunkyard.adapter.persistence;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import chunkyard.core.account.AccountId;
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
                .createQuery("from ServerEntity server join fetch server.createdBy order by server.licenceAcceptedAt",
                        ServerEntity.class)
                .getResultStream()
                .map(ServerEntity::toServer)
                .toList();
    }

    @Override
    @Transactional
    public void add(Server server, AccountId createdBy, Instant licenceAcceptedAt) {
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
        entity.createdBy = entityManager.getReference(AccountEntity.class, createdBy.value());
        entity.licenceAcceptedAt = licenceAcceptedAt;
        entityManager.persist(entity);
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
