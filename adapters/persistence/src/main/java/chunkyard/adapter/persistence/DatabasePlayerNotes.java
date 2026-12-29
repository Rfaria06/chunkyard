package chunkyard.adapter.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import chunkyard.core.player.PlayerId;
import chunkyard.core.player.Profile;
import chunkyard.core.player.port.PlayerNotes;
import chunkyard.core.server.ServerId;

@ApplicationScoped
class DatabasePlayerNotes implements PlayerNotes {

    private final EntityManager entityManager;

    DatabasePlayerNotes(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public List<Note> of(ServerId server) {
        return entityManager.createQuery("from PlayerEntity where serverId = :server", PlayerEntity.class)
                .setParameter("server", server.value())
                .getResultStream()
                .map(PlayerEntity::toNote)
                .toList();
    }

    @Override
    @Transactional
    public void seen(ServerId server, Profile who, Instant at) {
        PlayerEntity player = remember(server, who);
        if (player.lastSeen == null || at.isAfter(player.lastSeen)) {
            player.lastSeen = at;
        }
    }

    @Override
    @Transactional
    public void bannedUntil(ServerId server, Profile who, Optional<Instant> end) {
        remember(server, who).bannedUntil = end.orElse(null);
    }

    private PlayerEntity remember(ServerId server, Profile who) {
        PlayerEntity player = entityManager.find(PlayerEntity.class,
                new PlayerEntity.Key(server.value(), who.id().value()));
        if (player == null) {
            player = new PlayerEntity();
            player.serverId = server.value();
            player.id = who.id().value();
            player.name = who.name();
            entityManager.persist(player);
        }
        player.name = who.name();
        return player;
    }

    @Override
    @Transactional
    public List<BanEnd> endingBefore(Instant time) {
        return entityManager.createQuery("from PlayerEntity where bannedUntil <= :time", PlayerEntity.class)
                .setParameter("time", time)
                .getResultStream()
                .map(player -> new BanEnd(new ServerId(player.serverId), new PlayerId(player.id)))
                .toList();
    }
}
