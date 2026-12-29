package chunkyard.adapter.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import chunkyard.core.player.PlayerId;
import chunkyard.core.player.Profile;
import chunkyard.core.player.port.PlayerNotes.Note;

@Entity
@Table(name = "player")
@IdClass(PlayerEntity.Key.class)
class PlayerEntity {

    @Id
    @Column(name = "server_id")
    UUID serverId;

    @Id
    UUID id;

    String name;

    @Column(name = "last_seen")
    Instant lastSeen;

    @Column(name = "banned_until")
    Instant bannedUntil;

    Note toNote() {
        return new Note(new Profile(new PlayerId(id), name), Optional.ofNullable(lastSeen), Optional.ofNullable(bannedUntil));
    }

    record Key(UUID serverId, UUID id) {
    }
}
