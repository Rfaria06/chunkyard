package chunkyard.adapter.persistence;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

@Entity
@Table(name = "helper")
@IdClass(HelperEntity.Key.class)
class HelperEntity {

    @Id
    @Column(name = "account_id")
    UUID accountId;

    @Id
    @Column(name = "server_id")
    UUID serverId;

    record Key(UUID accountId, UUID serverId) {
    }
}
