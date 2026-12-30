package chunkyard.adapter.persistence;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import chunkyard.core.server.Archived;
import chunkyard.core.server.JoinKey;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerKind;
import chunkyard.core.server.Picture;

@Entity
@Table(name = "server")
class ServerEntity {

    @Id
    UUID id;

    String name;

    @Enumerated(EnumType.STRING)
    Picture picture;

    @Enumerated(EnumType.STRING)
    ServerKind kind;

    String version;

    int java;

    int memory;

    int port;

    @Column(name = "join_key")
    String joinKey;

    boolean wanted;

    boolean daring;

    @Column(name = "last_played")
    Instant lastPlayed;

    @Column(name = "played_millis")
    long playedMillis;

    @Column(name = "archived_at")
    Instant archivedAt;

    @Column(name = "archived_by")
    String archivedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    AccountEntity createdBy;

    @Column(name = "licence_accepted_at")
    Instant licenceAcceptedAt;

    Archived toArchived() {
        return new Archived(toServer(), archivedAt, Optional.ofNullable(archivedBy));
    }

    Server toServer() {
        return new Server(new ServerId(id), name, picture, kind, version, java, memory, port,
                new JoinKey(joinKey), createdBy.name, wanted, daring, Optional.ofNullable(lastPlayed),
                Duration.ofMillis(playedMillis));
    }
}
