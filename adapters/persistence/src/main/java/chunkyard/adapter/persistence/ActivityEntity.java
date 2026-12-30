package chunkyard.adapter.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import chunkyard.core.activity.Activity;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.server.ServerId;

@Entity
@Table(name = "activity")
class ActivityEntity {

    @Id
    UUID id;

    Instant at;

    @Enumerated(EnumType.STRING)
    What what;

    @Column(name = "by")
    String who;

    @Column(name = "server_id")
    UUID serverId;

    @Column(name = "server_name")
    String serverName;

    String about;

    String before;

    String after;

    UUID target;

    static ActivityEntity of(Activity activity) {
        ActivityEntity entity = new ActivityEntity();
        entity.id = activity.id();
        entity.at = activity.at();
        entity.what = activity.what();
        entity.who = activity.by().orElse(null);
        entity.serverId = activity.server().map(ServerId::value).orElse(null);
        entity.serverName = activity.serverName().orElse(null);
        entity.about = activity.about();
        entity.before = activity.before();
        entity.after = activity.after();
        entity.target = activity.target().orElse(null);
        return entity;
    }

    Activity toActivity() {
        return new Activity(id, at, what, Optional.ofNullable(who), Optional.ofNullable(serverId).map(ServerId::new),
                Optional.ofNullable(serverName), about, before, after, Optional.ofNullable(target));
    }
}
