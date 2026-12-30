package chunkyard.adapter.rest;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.adapter.rest.ModsResource.SetbackView;
import chunkyard.core.mod.Friends;
import chunkyard.core.mod.ModFit;
import chunkyard.core.mod.Release;
import chunkyard.core.mod.UpgradeSetback;
import chunkyard.core.server.ServerId;
import chunkyard.core.upgrade.ManageUpgrades;
import chunkyard.core.upgrade.NextVersion;
import chunkyard.core.upgrade.UpgradeCheck;
import chunkyard.core.upgrade.Upgrades;
import io.smallrye.common.annotation.RunOnVirtualThread;

/** Newer versions of Minecraft for a server. An upgrade changes its mods and its Java as well. */
@Path("/api/v1/servers/{id}/upgrades")
@RunOnVirtualThread
class UpgradesResource {

    private final ManageUpgrades upgrades;
    private final CurrentActor actor;
    private final Addresses addresses;

    UpgradesResource(ManageUpgrades upgrades, CurrentActor actor, Addresses addresses) {
        this.upgrades = upgrades;
        this.actor = actor;
        this.addresses = addresses;
    }

    @GET
    @Operation(operationId = "listUpgrades", summary = "Which version of Minecraft a server can get next")
    public UpgradesView list(@PathParam("id") UUID server) {
        return UpgradesView.of(upgrades.list(actor.get(), new ServerId(server)));
    }

    @GET
    @Path("{version}")
    @Operation(operationId = "checkUpgrade", summary = "Whether a server and its mods are ready for a newer version")
    public CheckView check(@PathParam("id") UUID server, @PathParam("version") String version) {
        return CheckView.of(upgrades.check(actor.get(), new ServerId(server), version));
    }

    @POST
    @Path("{version}")
    @Operation(operationId = "upgrade", summary = "Move a server to a newer version",
            description = """
                    Answers at once. Whoever is playing gets a warning. Then the server is backed up, gets everything it needs \
                    and starts. If it does not start, it goes back on its own.""")
    public ServerView upgrade(@PathParam("id") UUID server, @PathParam("version") String version, Wish wish) {
        boolean anyway = Boolean.TRUE.equals(wish.anyway());
        return ServerView.of(upgrades.upgrade(actor.get(), new ServerId(server), version, anyway), addresses);
    }

    @POST
    @Path("undo")
    @Operation(operationId = "undoUpgrade", summary = "Take a server back to the moment right before its last upgrade",
            description = "Answers at once. The current state is backed up before, so that you can come back to it.")
    public JobView undo(@PathParam("id") UUID server) {
        return JobView.of(upgrades.undo(actor.get(), new ServerId(server)));
    }

    @PUT
    @Path("{version}/reminder")
    @Operation(operationId = "remindOfUpgrade", summary = "Choose whether Chunkyard tells you about a newer version")
    public UpgradesView remind(@PathParam("id") UUID server, @PathParam("version") String version, Reminder reminder) {
        return UpgradesView.of(upgrades.remind(actor.get(), new ServerId(server), version,
                Boolean.TRUE.equals(reminder.on())));
    }

    @PUT
    @Path("unfinished")
    @Operation(operationId = "wantUnfinishedVersions",
            summary = "Choose whether a server may also get versions that are not finished yet",
            description = """
                    That is about the next Minecraft while Mojang still works on it, and about builds of Paper, NeoForge or Forge \
                    that their makers do not call stable.""")
    public UpgradesView dare(@PathParam("id") UUID server, Reminder wish) {
        return UpgradesView.of(upgrades.dare(actor.get(), new ServerId(server), Boolean.TRUE.equals(wish.on())));
    }

    @Schema(name = "UpgradeWish")
    record Wish(@Schema(description = """
            Whether to turn off the mods or plugins that are not ready. Otherwise the server keeps its version if there are \
            any""") Boolean anyway) {
    }

    @Schema(name = "UpgradeReminder", requiredProperties = {"on"})
    record Reminder(Boolean on) {
    }

    @Schema(name = "Upgrades", requiredProperties = {"friends", "unfinished", "newer", "reminder"})
    record UpgradesView(
            @Schema(description = "The versions of the game that friends can join with, newest first") List<String> friends,
            @Schema(description = "Whether versions that are not finished yet count as well") boolean unfinished,
            @Schema(description = "Every newer version, newest first") List<String> newer,
            @Schema(description = "The best one of them. Left out if there is none, or if nobody could look yet")
            NextView next,
            @Schema(description = "Whether Chunkyard tells you about that one") boolean reminder,
            @Schema(description = "The last upgrade, as long as you can undo it") DoneView last,
            @Schema(description = "Why the last try did not work out") UpgradeSetbackView setback) {

        private static UpgradesView of(Upgrades upgrades) {
            return new UpgradesView(upgrades.friends(), upgrades.daring(), upgrades.newer(),
                    upgrades.next().map(NextView::of).orElse(null),
                    upgrades.reminder(), upgrades.last().map(DoneView::of).orElse(null),
                    upgrades.setback().map(UpgradeSetbackView::of).orElse(null));
        }
    }

    @Schema(name = "NextVersion", requiredProperties = {"version", "ready", "software", "missing"})
    record NextView(String version, boolean ready,
            @Schema(description = "Whether the software that loads the mods or plugins is ready") boolean software,
            @Schema(description = "How many mods or plugins are not ready") int missing) {

        private static NextView of(NextVersion next) {
            return new NextView(next.version(), next.isReady(), next.software(), next.missing());
        }
    }

    @Schema(name = "LastUpgrade", requiredProperties = {"from", "at", "backup", "playedMinutes"})
    record DoneView(@Schema(description = "The version before") String from, Instant at, String by,
            @Schema(description = "The server as it was right before") UUID backup,
            @Schema(description = "How long somebody has played since then") long playedMinutes) {

        private static DoneView of(Upgrades.Done done) {
            return new DoneView(done.from(), done.at(), done.by().orElse(null), done.backup().value(),
                    done.played().toMinutes());
        }
    }

    @Schema(name = "UpgradeSetback", requiredProperties = {"version", "why"})
    record UpgradeSetbackView(@Schema(description = "The one it should have got") String version, SetbackView why) {

        static UpgradeSetbackView of(UpgradeSetback setback) {
            return new UpgradeSetbackView(setback.version(), SetbackView.of(setback.setback()));
        }
    }

    @Schema(name = "UpgradeCheck", requiredProperties = {"version", "java", "ready", "software", "finished", "mods", "enoughRoom",
            "free", "needed"})
    record CheckView(String version, @Schema(description = "The Java it would run on") int java,
            @Schema(description = "Whether everything can come along") boolean ready,
            @Schema(description = "Whether the software that loads the mods or plugins is ready") boolean software,
            @Schema(description = "Whether the makers of that and of Minecraft call it finished") boolean finished,
            @Schema(description = "Every mod or plugin that is turned on, by name") List<FitView> mods,
            boolean enoughRoom, @Schema(description = "Room on the disk, in bytes") long free,
            @Schema(description = "How much of it the upgrade needs, with the backup before it") long needed) {

        private static CheckView of(UpgradeCheck check) {
            return new CheckView(check.version(), check.java(), check.isReady(), check.software(), check.finished(),
                    check.mods().stream().map(FitView::of).toList(), check.hasRoom(), check.free(), check.needed());
        }
    }

    @Schema(name = "ModFit", requiredProperties = {"name", "friends", "fit", "others"})
    record FitView(String name, Friends friends,
            @Schema(description = "Left out if the catalog does not know this file") String project,
            @Schema(description = "Where you can read about it") String page, ModFit.Fit fit,
            @Schema(description = "The names of those that are in its way") List<String> others) {

        static FitView of(ModFit fit) {
            Optional<Release> release = fit.mod().release();
            return new FitView(fit.mod().name(), fit.mod().friends(), release.map(Release::project).orElse(null),
                    release.map(Release::page).filter(page -> !page.isEmpty()).orElse(null), fit.fit(), fit.others());
        }
    }
}
