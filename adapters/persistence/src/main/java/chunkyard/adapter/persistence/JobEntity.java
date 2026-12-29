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

import chunkyard.core.ErrorCode;
import chunkyard.core.job.Job;
import chunkyard.core.job.JobEnd;
import chunkyard.core.job.JobId;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobResult;
import chunkyard.core.server.ServerId;

@Entity
@Table(name = "job")
class JobEntity {

    @Id
    UUID id;

    @Enumerated(EnumType.STRING)
    JobKind kind;

    @Column(name = "server_id")
    UUID serverId;

    UUID target;

    @Column(name = "started_by")
    String startedBy;

    @Column(name = "started_at")
    Instant startedAt;

    @Column(name = "ended_at")
    Instant endedAt;

    @Enumerated(EnumType.STRING)
    JobEnd.Outcome outcome;

    @Enumerated(EnumType.STRING)
    ErrorCode problem;

    Integer backups;

    Integer damaged;

    Long bytes;

    @Column(name = "new_bytes")
    Long newBytes;

    Integer updates;

    static JobEntity of(Job job) {
        JobEntity entity = new JobEntity();
        entity.id = job.id().value();
        entity.kind = job.kind();
        entity.serverId = job.server().map(ServerId::value).orElse(null);
        entity.target = job.target().orElse(null);
        entity.startedBy = job.startedBy().orElse(null);
        entity.startedAt = job.startedAt();
        return entity;
    }

    void end(JobEnd end) {
        endedAt = end.at();
        outcome = end.outcome();
        problem = end.problem().orElse(null);
        backups = end.result().backups();
        damaged = end.result().damaged();
        bytes = end.result().bytes();
        newBytes = end.result().newBytes();
        updates = end.result().updates();
    }

    Job toJob() {
        return new Job(new JobId(id), kind, Optional.ofNullable(serverId).map(ServerId::new), Optional.ofNullable(target),
                Optional.ofNullable(startedBy), startedAt, endedAt == null ? Optional.empty() : Optional.of(new JobEnd(
                        endedAt, outcome, Optional.ofNullable(problem), new JobResult(backups, damaged, bytes, newBytes,
                                updates == null ? 0 : updates))));
    }
}
