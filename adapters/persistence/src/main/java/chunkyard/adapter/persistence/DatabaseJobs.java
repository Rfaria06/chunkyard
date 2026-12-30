package chunkyard.adapter.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import chunkyard.core.job.Job;
import chunkyard.core.job.JobEnd;
import chunkyard.core.job.JobId;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.port.Jobs;
import chunkyard.core.server.ServerId;

@ApplicationScoped
class DatabaseJobs implements Jobs {

    private final EntityManager entityManager;

    DatabaseJobs(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public void add(Job job) {
        entityManager.persist(JobEntity.of(job));
    }

    @Override
    @Transactional
    public void end(JobId id, JobEnd end) {
        JobEntity job = entityManager.find(JobEntity.class, id.value());
        // The one that deletes a server goes together with it.
        if (job != null) {
            job.end(end);
        }
    }

    @Override
    @Transactional
    public List<Job> unfinished() {
        return entityManager.createQuery("from JobEntity where endedAt is null order by startedAt", JobEntity.class)
                .getResultStream()
                .map(JobEntity::toJob)
                .toList();
    }

    @Override
    @Transactional
    public List<Job> ended(int most) {
        return entityManager
                .createQuery("from JobEntity where endedAt is not null order by startedAt desc", JobEntity.class)
                .setMaxResults(most)
                .getResultStream()
                .map(JobEntity::toJob)
                .toList();
    }

    @Override
    @Transactional
    public Optional<Job> lastEnded(JobKind kind, Optional<ServerId> server) {
        return entityManager
                .createQuery("from JobEntity where endedAt is not null and kind = :kind "
                        + "and serverId is not distinct from :server order by startedAt desc", JobEntity.class)
                .setParameter("kind", kind)
                .setParameter("server", server.map(ServerId::value).orElse(null))
                .setMaxResults(1)
                .getResultStream()
                .map(JobEntity::toJob)
                .findFirst();
    }

    @Override
    @Transactional
    public void forgetBefore(Instant time) {
        entityManager.createStatement("delete JobEntity where endedAt < :time").setParameter("time", time).execute();
    }
}
