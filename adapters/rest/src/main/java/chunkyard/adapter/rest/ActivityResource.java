package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.activity.Activity;
import chunkyard.core.activity.ActivityFilter;
import chunkyard.core.activity.ViewActivity;
import chunkyard.core.server.ServerId;

@Path("/api/v1/activity")
class ActivityResource {

    private final ViewActivity activity;
    private final CurrentActor actor;

    ActivityResource(ViewActivity activity, CurrentActor actor) {
        this.activity = activity;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "listActivity", summary = "What people and Chunkyard did, newest first, up to 50 at a time",
            description = "To see what came earlier, ask again with the time of the last one you got as `before`.")
    public List<ActivityView> list(
            @Schema(description = "Only what this person or player did") @QueryParam("by") String by,
            @Schema(description = "Only what Chunkyard did on its own") @QueryParam("unasked") @DefaultValue("false")
            boolean unasked,
            @Schema(description = "Only what happened on this server") @QueryParam("server") UUID server,
            @QueryParam("topic") Activity.Topic topic,
            @Schema(description = "Only what happened earlier") @QueryParam("before") Instant before) {
        return activity.find(actor.get(), new ActivityFilter(Optional.ofNullable(by), unasked,
                Optional.ofNullable(server).map(ServerId::new).map(Set::of), Optional.ofNullable(topic),
                Optional.ofNullable(before))).stream().map(ActivityView::of).toList();
    }

    @GET
    @Path("people")
    @Operation(operationId = "listActivePeople", summary = "The names of everybody who did something")
    public List<String> people() {
        return activity.people(actor.get());
    }

    @Schema(name = "Activity", requiredProperties = {"id", "at", "what", "topic", "about", "before", "after"})
    record ActivityView(UUID id, Instant at, Activity.What what, Activity.Topic topic,
            @Schema(description = "The person or player who did it. Left out if Chunkyard did it on its own") String by,
            @Schema(description = "Left out if it is about Chunkyard itself. The server can be gone by now") UUID server,
            @Schema(description = "What the server was called then") String serverName,
            @Schema(description = "What it happened to, such as the name of a player or a mod. Often empty") String about,
            @Schema(description = "What it was, if something changed") String before,
            @Schema(description = "What it became, or the code of what went wrong") String after,
            @Schema(description = "What to name to take it back") UUID target) {

        static ActivityView of(Activity activity) {
            return new ActivityView(activity.id(), activity.at(), activity.what(), activity.what().topic(),
                    activity.by().orElse(null), activity.server().map(ServerId::value).orElse(null),
                    activity.serverName().orElse(null), activity.about(), activity.before(), activity.after(),
                    activity.target().orElse(null));
        }
    }
}
