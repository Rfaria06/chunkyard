package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.UUID;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.job.Job;
import chunkyard.core.job.JobEnd;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobNow;
import chunkyard.core.server.ServerId;

@Schema(name = "Job", requiredProperties = {"id", "kind", "startedAt", "percent"})
record JobView(UUID id, JobKind kind,
        @Schema(description = "Empty if it is for all servers") UUID server,
        @Schema(description = "The backup to go back to, or the world to delete") UUID target,
        @Schema(description = "Empty if Chunkyard did it on its own") String startedBy,
        Instant startedAt, int percent,
        @Schema(description = "Empty while it runs") End end) {

    static JobView of(JobNow now) {
        Job job = now.job();
        return new JobView(job.id().value(), job.kind(), job.server().map(ServerId::value).orElse(null),
                job.target().orElse(null), job.startedBy().orElse(null), job.startedAt(), now.percent(),
                job.end().map(End::of).orElse(null));
    }

    @Schema(name = "JobEnd", requiredProperties = {"at", "outcome", "backups", "damaged", "bytes", "newBytes", "updates"})
    record End(Instant at, JobEnd.Outcome outcome, @Schema(description = "Why it failed") ApiError problem,
            @Schema(description = "How many backups were cleaned up or checked") int backups,
            @Schema(description = "How many of them nobody can go back to") int damaged,
            @Schema(description = "The size of the backup, or how much was freed") long bytes,
            @Schema(description = "How much of the backup was not stored before") long newBytes,
            @Schema(description = "How many updates were found, or how many servers could get a newer Minecraft") int updates) {

        private static End of(JobEnd end) {
            return new End(end.at(), end.outcome(), end.problem().map(ApiError::of).orElse(null),
                    end.result().backups(), end.result().damaged(), end.result().bytes(), end.result().newBytes(),
                    end.result().updates());
        }
    }
}
