package chunkyard.core.activity;

import java.time.Instant;
import java.util.Optional;

import chunkyard.core.ErrorCode;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.job.Job;
import chunkyard.core.job.JobEnd;
import chunkyard.core.job.JobEnd.Outcome;
import chunkyard.core.job.JobNow;
import chunkyard.core.job.JobWatcher;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerEvents;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;

/** Puts into the {@link Diary} what happens on the servers, and what comes out of the work that Chunkyard does by itself. */
public final class Chronicle implements ServerEvents, JobWatcher {

    private final Diary diary;
    private final ServerFleet fleet;

    public Chronicle(Diary diary, ServerFleet fleet) {
        this.diary = diary;
        this.fleet = fleet;
    }

    @Override
    public void joined(Server server, String name, Instant at) {
        diary.note(at, Optional.of(name), Optional.of(server), What.JOINED, "", "", "");
    }

    @Override
    public void left(Server server, String name, Instant at) {
        diary.note(at, Optional.of(name), Optional.of(server), What.LEFT, "", "", "");
    }

    @Override
    public void failed(Server server, ErrorCode problem, Instant at) {
        diary.note(at, Optional.empty(), Optional.of(server), What.FAILED, "", "", problem.name());
    }

    /** Only the jobs that somebody would want to know about later. The others are on the page with the scheduled tasks. */
    @Override
    public void changed(JobNow now) {
        Job job = now.job();
        if (job.end().isEmpty()) {
            return;
        }
        JobEnd end = job.end().get();
        switch (job.kind()) {
            case BACK_UP -> {
                if (end.outcome() == Outcome.DONE) {
                    note(job, What.BACKED_UP, "");
                } else if (end.outcome() == Outcome.FAILED) {
                    note(job, What.BACKUP_FAILED, end.problem().map(ErrorCode::name).orElse(""));
                }
            }
            case CLEAN_UP -> {
                if (end.result().backups() > 0) {
                    note(job, What.BACKUPS_CLEANED_UP, String.valueOf(end.result().backups()));
                }
                diary.forgetOld();
            }
            case CHECK -> {
                if (end.result().damaged() > 0) {
                    note(job, What.BACKUPS_DAMAGED, String.valueOf(end.result().damaged()));
                }
            }
            default -> {
                // Whoever does the work writes it down, or nobody has to know.
            }
        }
    }

    private void note(Job job, What what, String after) {
        Optional<ServerId> server = job.server();
        if (server.isPresent() && !fleet.has(server.get())) {
            return;
        }
        diary.note(job.end().orElseThrow().at(), job.startedBy(), server.map(id -> fleet.now(id).server()), what, "", "",
                after);
    }
}
