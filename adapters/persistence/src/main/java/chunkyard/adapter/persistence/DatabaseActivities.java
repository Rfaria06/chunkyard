package chunkyard.adapter.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import chunkyard.core.activity.Activity;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.ActivityFilter;
import chunkyard.core.activity.port.Activities;
import chunkyard.core.server.ServerId;

@ApplicationScoped
class DatabaseActivities implements Activities {

    private final EntityManager entityManager;

    DatabaseActivities(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public void add(Activity activity) {
        entityManager.persist(ActivityEntity.of(activity));
    }

    @Override
    @Transactional
    public List<Activity> find(ActivityFilter filter, int most) {
        List<String> conditions = new ArrayList<>(List.of("1 = 1"));
        Map<String, Object> values = new HashMap<>();
        filter.by().ifPresent(name -> {
            conditions.add("who = :who");
            values.put("who", name);
        });
        if (filter.unasked()) {
            conditions.add("who is null");
        }
        filter.servers().ifPresent(servers -> {
            conditions.add("serverId in :servers");
            values.put("servers", servers.stream().map(ServerId::value).toList());
        });
        filter.topic().ifPresent(topic -> {
            conditions.add("what in :whats");
            values.put("whats", Arrays.stream(What.values()).filter(what -> what.topic() == topic).toList());
        });
        filter.before().ifPresent(time -> {
            conditions.add("at < :before");
            values.put("before", time);
        });
        var query = entityManager.createQuery(
                "from ActivityEntity where " + String.join(" and ", conditions) + " order by at desc", ActivityEntity.class);
        values.forEach(query::setParameter);
        return query.setMaxResults(most).getResultStream().map(ActivityEntity::toActivity).toList();
    }

    @Override
    @Transactional
    public List<String> people(Optional<Set<ServerId>> servers) {
        var query = entityManager.createQuery("select distinct who from ActivityEntity where who is not null"
                + (servers.isPresent() ? " and serverId in :servers" : ""), String.class);
        servers.ifPresent(some -> query.setParameter("servers", some.stream().map(ServerId::value).toList()));
        return query.getResultStream().sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }

    @Override
    @Transactional
    public void forgetBefore(Instant time) {
        entityManager.createStatement("delete ActivityEntity where at < :time").setParameter("time", time).execute();
    }
}
