package chunkyard.adapter.rest;

import java.util.List;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.backup.BackupSettings;
import chunkyard.core.backup.Keeping;
import chunkyard.core.backup.ManageBackups;

@Path("/api/v1/backup-settings")
class BackupSettingsResource {

    private final ManageBackups backups;
    private final CurrentActor actor;

    BackupSettingsResource(ManageBackups backups, CurrentActor actor) {
        this.backups = backups;
        this.actor = actor;
    }

    @GET
    @Operation(operationId = "getBackupSettings", summary = "Where backups are kept and how often they are made")
    public SettingsView get() {
        return SettingsView.of(backups.settings(actor.get()));
    }

    @PUT
    @Path("hours")
    @Operation(operationId = "backUpEvery", summary = "Change how often a server is backed up while people play")
    public SettingsView change(Hours wish) {
        return SettingsView.of(backups.backUpEvery(actor.get(), wish.hours() == null ? 0 : wish.hours()));
    }

    @PUT
    @Path("keeping")
    @Operation(operationId = "keepBackups", summary = "Change how long backups without a name are kept",
            description = "What is too much then goes with the next clean-up.")
    public SettingsView keep(Time time) {
        return SettingsView.of(backups.keep(actor.get(), time.keeping() == null ? Keeping.MONTH : time.keeping()));
    }

    @Schema(name = "BackupKeeping", requiredProperties = {"keeping"})
    record Time(@Schema(description = """
            Always the last 12. After that, one a day and then one a week: for a week 7 and none, for a month 7 and 4, for a \
            quarter 14 and 13, for a year 30 and 52""") Keeping keeping) {
    }

    @Schema(requiredProperties = {"hours"})
    record Hours(Integer hours) {
    }

    @Schema(name = "BackupSettings", requiredProperties = {"place", "besideWorlds", "hours", "possibleHours",
            "keeping"})
    record SettingsView(@Schema(description = "A folder, or a bucket and its address") String place,
            @Schema(description = "Whether one broken disk would take the backups and the worlds") boolean besideWorlds,
            int hours, List<Integer> possibleHours,
            @Schema(description = "How far back they reach") Keeping keeping) {

        private static SettingsView of(BackupSettings settings) {
            return new SettingsView(settings.place().name(), settings.place().besideWorlds(), settings.hours(),
                    settings.possibleHours(), settings.keeping());
        }
    }
}
