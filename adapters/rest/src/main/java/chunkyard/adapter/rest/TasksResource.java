package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import chunkyard.core.backup.Attention;
import chunkyard.core.backup.ManageTasks;
import chunkyard.core.backup.ScheduledTask;
import chunkyard.core.job.JobId;
import chunkyard.core.job.JobKind;
import chunkyard.core.job.JobNow;
import chunkyard.core.server.ServerId;

/** What Chunkyard does on its own, and what it needs somebody for. */
@Path("/api/v1")
class TasksResource {

    private final ManageTasks tasks;
    private final CurrentActor actor;

    TasksResource(ManageTasks tasks, CurrentActor actor) {
        this.tasks = tasks;
        this.actor = actor;
    }

    @GET
    @Path("scheduled-tasks")
    @Operation(operationId = "listTasks", summary = "Everything Chunkyard does again and again on its own")
    public List<TaskView> tasks() {
        return tasks.list(actor.get()).stream().map(TaskView::of).toList();
    }

    @POST
    @Path("scheduled-tasks/{id}/run")
    @Operation(operationId = "runTask", summary = "Run a scheduled task now")
    public JobView run(@PathParam("id") String task) {
        return JobView.of(tasks.run(actor.get(), task));
    }

    @GET
    @Path("jobs")
    @Operation(operationId = "listJobs", summary = "Long work that is running, and then what has ended, newest first")
    public List<JobView> jobs() {
        return tasks.jobs(actor.get()).stream().map(JobView::of).toList();
    }

    @POST
    @Path("jobs/{id}/stop")
    @APIResponse(responseCode = "204", description = "Stops soon")
    @Operation(operationId = "stopJob", summary = "Stop a job and leave everything as it was before")
    public void stop(@PathParam("id") UUID job) {
        tasks.stop(actor.get(), new JobId(job));
    }

    @GET
    @Path("attention")
    @Operation(operationId = "listAttention", summary = "Everything that needs somebody")
    public List<AttentionView> attention() {
        return tasks.attention(actor.get()).stream().map(AttentionView::of).toList();
    }

    @Schema(name = "ScheduledTask", requiredProperties = {"id", "kind", "rhythm"})
    record TaskView(String id, JobKind kind, @Schema(description = "Empty if it is for all servers") UUID server,
            ScheduledTask.Rhythm rhythm,
            @Schema(description = "The time between two runs, if it does not run at a certain hour") Integer hours,
            @Schema(description = "Empty if it waits until somebody plays again. In the past if it is about to start")
            Instant next,
            @Schema(description = "The run that is going on right now") JobView running,
            @Schema(description = "The last run that ended") JobView last) {

        private static TaskView of(ScheduledTask task) {
            return new TaskView(task.id(), task.kind(), task.server().map(ServerId::value).orElse(null), task.rhythm(),
                    task.hours() == 0 ? null : task.hours(), task.next().orElse(null),
                    task.running().map(JobView::of).orElse(null),
                    task.last().map(job -> JobView.of(new JobNow(job, 100))).orElse(null));
        }
    }

    @Schema(name = "Attention", requiredProperties = {"kind"})
    record AttentionView(Attention.Kind kind,
            @Schema(description = "Left out if it is about all servers") UUID server,
            @Schema(description = "The scheduled task it is about") TaskView task,
            @Schema(description = "Why that task failed") ApiError problem,
            @Schema(description = """
                    How many updates there are, or how many mods or plugins are not ready for a new version of Minecraft. Zero \
                    if the software that loads them is not ready""") Integer count,
            @Schema(description = "The new version of Minecraft or of the modpack it is about") String version) {

        private static final Set<Attention.Kind> COUNTED = Set.of(Attention.Kind.UPDATES, Attention.Kind.UPGRADE_WAITING);

        private static AttentionView of(Attention attention) {
            return new AttentionView(attention.kind(), attention.server().map(ServerId::value).orElse(null),
                    attention.task().map(TaskView::of).orElse(null), attention.problem().map(ApiError::of).orElse(null),
                    COUNTED.contains(attention.kind()) ? attention.count() : null, attention.version().orElse(null));
        }
    }
}
