package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.server.ServerId;
import chunkyard.core.setting.ManageSettings;
import chunkyard.core.setting.Setting;
import chunkyard.core.setting.SettingChange;
import chunkyard.core.setting.SettingNow;

@Path("/api/v1/servers/{id}/settings")
class SettingsResource {

    private final ManageSettings settings;
    private final CurrentActor actor;

    SettingsResource(ManageSettings settings, CurrentActor actor) {
        this.settings = settings;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "listSettings", summary = "Every setting that a server's version of Minecraft has")
    public List<SettingView> list(@PathParam("id") UUID server) {
        return settings.list(actor.get(), new ServerId(server)).stream().map(SettingView::of).toList();
    }

    @PUT
    @Path("{setting}")
    @Operation(operationId = "changeSetting", summary = "Change a setting",
            description = "Answers with all settings as they are afterwards.")
    public List<SettingView> change(@PathParam("id") UUID server, @PathParam("setting") Setting setting, NewValue value) {
        return settings.change(actor.get(), new ServerId(server), setting, value.value() == null ? "" : value.value())
                .stream().map(SettingView::of).toList();
    }

    @GET
    @Path("changes")
    @Operation(operationId = "listSettingChanges", summary = "Who changed which setting, newest first",
            description = "To take a change back, set the value from before.")
    public List<ChangeView> changes(@PathParam("id") UUID server) {
        return settings.changes(actor.get(), new ServerId(server)).stream().map(ChangeView::of).toList();
    }

    @Schema(name = "SettingValue", requiredProperties = {"value"})
    record NewValue(@Schema(description = "Always as text, such as \"true\" or \"20\"") String value) {
    }

    @Schema(name = "ServerSetting", requiredProperties = {"name", "group", "kind", "value", "normal", "choices", "min", "max",
            "applies", "waiting"})
    record SettingView(Setting name, Setting.Group group, Setting.Kind kind,
            @Schema(description = "Somebody can have set another one than the choices in the game or in a file")
            String value,
            @Schema(description = "What it is if nobody changes it") String normal,
            @Schema(description = "Only for a switch or a choice") List<String> choices,
            @Schema(description = "For a number, or the fewest letters of a text") int min,
            @Schema(description = "For a number, or the most letters of a text") int max,
            @Schema(description = "When a change counts") SettingNow.Applies applies,
            @Schema(description = "Whether the running server still follows the value from before") boolean waiting) {

        private static SettingView of(SettingNow now) {
            return new SettingView(now.setting(), now.setting().group(), now.setting().kind(), now.value(), now.normal(),
                    now.setting().choices(), now.min(), now.max(), now.applies(), now.waiting());
        }
    }

    @Schema(name = "SettingChange", requiredProperties = {"setting", "before", "after", "by", "at"})
    record ChangeView(Setting setting, String before, String after, String by, Instant at) {

        private static ChangeView of(SettingChange change) {
            return new ChangeView(change.setting(), change.before(), change.after(), change.by(), change.at());
        }
    }
}
