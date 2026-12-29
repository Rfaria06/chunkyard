package chunkyard.adapter.rest;

import java.util.List;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.backup.BackupSettings;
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

    @Schema(requiredProperties = {"hours"})
    record Hours(Integer hours) {
    }

    @Schema(name = "BackupSettings", requiredProperties = {"place", "besideWorlds", "hours", "possibleHours"})
    record SettingsView(@Schema(description = "A folder, or a bucket and its address") String place,
            @Schema(description = "Whether one broken disk would take the backups and the worlds") boolean besideWorlds,
            int hours, List<Integer> possibleHours) {

        private static SettingsView of(BackupSettings settings) {
            return new SettingsView(settings.place().name(), settings.place().besideWorlds(), settings.hours(),
                    settings.possibleHours());
        }
    }
}
