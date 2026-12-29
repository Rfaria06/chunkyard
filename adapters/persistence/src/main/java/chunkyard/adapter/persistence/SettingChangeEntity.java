package chunkyard.adapter.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import chunkyard.core.setting.Setting;
import chunkyard.core.setting.SettingChange;

@Entity
@Table(name = "setting_change")
class SettingChangeEntity {

    @Id
    UUID id;

    @Column(name = "server_id")
    UUID serverId;

    @Column(name = "changed_at")
    Instant changedAt;

    @Column(name = "changed_by")
    String changedBy;

    @Enumerated(EnumType.STRING)
    Setting setting;

    String before;

    String after;

    SettingChange toChange() {
        return new SettingChange(setting, before, after, changedBy, changedAt);
    }
}
