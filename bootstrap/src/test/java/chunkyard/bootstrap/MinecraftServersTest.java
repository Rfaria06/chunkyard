package chunkyard.bootstrap;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import jakarta.inject.Inject;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientImpl;
import com.github.dockerjava.httpclient5.ApacheDockerHttpClient;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.FilePayload;
import com.microsoft.playwright.options.RequestOptions;
import com.microsoft.playwright.options.SelectOption;

import chunkyard.core.account.AccountId;
import chunkyard.core.account.Actor;
import chunkyard.core.server.ControlServer;
import chunkyard.core.server.HealthWatch;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.ViewServers;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;

/** Everything is real here except Minecraft: servers run in the Docker of this computer, see {@link StandInReleases}. */
@QuarkusTest
class MinecraftServersTest {

    /** The first server may have to wait until Docker has downloaded Java. */
    private static final double PATIENCE = 120_000;

    @TestHTTPResource
    URI app;

    @Inject
    ViewServers viewServers;

    @Inject
    ControlServer controlServer;

    @Inject
    HealthWatch healthWatch;

    @Inject
    StandInModpacks modpacks;

    @Inject
    DataSource database;

    private Visitor visitor;

    @BeforeEach
    void openBrowser() {
        visitor = new Visitor(app);
    }

    /** The servers are stopped first, because Chunkyard would start one again that just disappears. */
    @AfterEach
    void cleanUp() throws IOException, InterruptedException {
        try {
            visitor.close();
        } finally {
            removeServers();
        }
    }

    private void removeServers() throws IOException, InterruptedException {
        Actor cleaner = new Actor(new AccountId(new UUID(0, 0)), "clean-up", true);
        var config = DefaultDockerClientConfig.createDefaultConfigBuilder().build();
        try (var docker = DockerClientImpl.getInstance(config,
                new ApacheDockerHttpClient.Builder().dockerHost(config.getDockerHost()).build())) {
            for (var now : viewServers.all(cleaner)) {
                stop(cleaner, now.server().id());
                String name = "chunkyard-" + now.server().id();
                try {
                    docker.removeContainerCmd(name).withForce(true).exec();
                    docker.removeNetworkCmd(name).exec();
                } catch (NotFoundException e) {
                    // An earlier test cleaned it up.
                }
            }
        }
    }

    private void waitUntilOneIsOnline() {
        Actor admin = new Actor(new AccountId(new UUID(0, 0)), "test", true);
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos((long) PATIENCE);
        while (System.nanoTime() < deadline
                && viewServers.all(admin).stream().noneMatch(now -> now.status().state() == ServerState.ONLINE)) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(50));
        }
    }

    private void stop(Actor cleaner, ServerId server) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos((long) PATIENCE);
        while (System.nanoTime() < deadline) {
            switch (viewServers.one(cleaner, server).status().state()) {
                case OFF, FAILED -> {
                    return;
                }
                case STARTING, ONLINE -> controlServer.stop(cleaner, server);
                default -> {
                    // It will soon be one of the others.
                }
            }
            Thread.sleep(50);
        }
    }

    @Test
    void aServerFromItsFirstClickToTheEnd() throws Exception {
        Page page = visitor.signIn("alex", "/");
        link(page, "New server").click();
        name(page).fill("Frostbite");
        button(page, "Create and start").click();
        assertThat(page).hasURL(Pattern.compile("/servers/new$"));
        page.getByLabel("I accept the Minecraft licence terms").check();
        button(page, "Create and start").click();

        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setLevel(1))).hasText("Frostbite 26.4.1");
        waitForState(page, "Online");
        String[] address = page.locator(".address > span").first().textContent().split(":");
        assertThat(address[0]).isEqualTo("localhost");
        String port = address.length > 1 ? address[1] : "25565";
        new Socket("localhost", Integer.parseInt(port)).close();
        assertThat(page.getByRole(AriaRole.MAIN)).containsText("Port " + port);

        link(page, "Console and files").click();
        Locator log = page.getByRole(AriaRole.LOG);
        assertThat(log).containsText("Done (0.123s)!");
        type(page, "/join mika");
        assertThat(log).containsText("mika joined the game");
        type(page, "lag");
        assertThat(log).containsText("Nothing to do.");
        page.getByLabel("Only problems").check();
        assertThat(log).not().containsText("mika joined the game");

        link(page, "Overview").click();
        assertThat(page.getByText("1 of 20")).isVisible();
        assertThat(page.getByText("Friends can use Minecraft 26.4.1 or 26.4.")).isVisible();
        String joinPage = link(page, "Open join page").getAttribute("href");
        try (Visitor friend = new Visitor(app)) {
            friend.page().navigate(joinPage);
            assertThat(friend.page().getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setLevel(1)))
                    .hasText("Join Frostbite");
            assertThat(friend.page().getByText("1 playing now")).isVisible();
            assertThat(friend.page().getByText("Send alex your Minecraft name.")).isVisible();
            assertThat(friend.page().getByText("Minecraft 26.4 works too.")).isVisible();

            friend.page().navigate("/join/made-up");
            assertThat(friend.page().getByText("This link does not work anymore.")).isVisible();
        }

        link(page, "Console and files").click();
        type(page, "leave mika");
        button(page, "Stop").click();
        waitForState(page, "Off");
        assertThat(log).containsText("All dimensions are saved");

        button(page, "Start").click();
        waitForState(page, "Online");
        assertThat(log).not().containsText("All dimensions are saved");
        for (int crash = 1; crash < 3; crash++) {
            type(page, "crash");
            assertThat(log.getByText("Done (0.123s)!")).hasCount(crash + 1,
                    new LocatorAssertions.HasCountOptions().setTimeout(PATIENCE));
        }
        type(page, "crash");
        waitForState(page, "Needs you");
        link(page, "Overview").click();
        assertThat(page.getByText("The server stopped on its own and could not stay online.")).isVisible();
        button(page, "Try again").click();
        waitForState(page, "Online");

        link(page, "Servers").first().click();
        assertThat(page.getByRole(AriaRole.ARTICLE).filter(new Locator.FilterOptions().setHasText("Frostbite")))
                .containsText(Pattern.compile("Port " + port + "\\s+Nobody is playing"));
    }

    @Test
    void aServerSaysHowItIsDoing() {
        Page page = visitor.signIn("alex", "/servers/new");
        createServer(page, "Cloudberry");
        String joinPage = link(page, "Open join page").getAttribute("href");

        link(page, "Console and files").click();
        type(page, "pause");
        waitForState(page, "Paused");
        assertThat(link(page, "Cloudberry")).containsText("paused");
        link(page, "Overview").click();
        assertThat(page.getByText("It goes on as soon as someone joins.")).isVisible();
        try (Visitor friend = new Visitor(app)) {
            friend.page().navigate(joinPage);
            assertThat(friend.page().getByText("Paused")).isVisible();
            assertThat(friend.page().getByText("Just join, and it goes on.")).isVisible();
        }

        link(page, "Console and files").click();
        type(page, "join mika");
        waitForState(page, "Online, 1 playing");
        link(page, "Overview").click();
        lookUntil(page, "Online, running well");
        assertThat(page.getByRole(AriaRole.MAIN)).containsText(Pattern.compile("Processor\\s+\\d+% of its limit\\s+Enough"));
        assertThat(page.getByRole(AriaRole.MAIN)).containsText(Pattern.compile("Memory\\s+0(?:\\.\\d)? of \\d+ GB\\s+Enough"));
        assertThat(page.getByText("1 player at most")).isVisible();

        link(page, "Console and files").click();
        type(page, "struggle");
        link(page, "Overview").click();
        lookUntil(page, "Online, struggling");
        assertThat(page.getByText(Pattern.compile("The game only runs at \\d\\d% of its speed, because it has more to do")))
                .isVisible();
        assertThat(link(page, "Open the settings")).isVisible();
    }

    /** Chunkyard does the same by itself, but takes its time. */
    private void lookUntil(Page page, String state) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos((long) PATIENCE);
        Locator there = page.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions().setHasText(state));
        while (System.nanoTime() < deadline && !there.isVisible()) {
            healthWatch.look();
            page.waitForTimeout(500);
        }
        waitForState(page, state);
    }

    @Test
    void aWorldGoesBackAndForthInTime() throws Exception {
        Page page = visitor.signIn("alex", "/servers/new");
        createServer(page, "Hearthwood");

        link(page, "World").click();
        assertThat(page.getByText("No backups yet")).isVisible();
        button(page, "Back up now").click();
        Locator backups = page.getByRole(AriaRole.LISTITEM);
        assertThat(backups).hasCount(1);
        assertThat(backups.first()).containsText("Made by alex");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(Pattern.compile("^More for (?!First world)"))).click();
        button(page, "Keep forever").click();
        name(page).fill("Before the castle");
        button(page, "Keep it").first().click();
        assertThat(backups.first()).containsText("Before the castle");
        assertThat(backups.first()).containsText("Kept forever");

        link(page, "Console and files").click();
        Locator log = page.getByRole(AriaRole.LOG);
        type(page, "build a castle");
        type(page, "buildings");
        assertThat(log).containsText("Here stands a tree, a castle");
        link(page, "World").click();
        button(page, "Go back to this").click();
        assertThat(page.getByText("Everything built after that moment disappears from the world.")).isVisible();
        button(page, "Go back").click();
        assertThat(page.getByText("Hearthwood went back to"))
                .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(PATIENCE));
        waitForState(page, "Online");
        link(page, "Console and files").click();
        type(page, "buildings");
        assertThat(log).containsText("Here stands a tree");
        assertThat(log).not().containsText("castle");

        link(page, "World").click();
        assertThat(backups).hasCount(2);
        button(page, "Undo").click();
        button(page, "Go back").click();
        assertThat(backups).hasCount(3, new LocatorAssertions.HasCountOptions().setTimeout(PATIENCE));
        waitForState(page, "Online");
        link(page, "Console and files").click();
        type(page, "buildings");
        assertThat(log).containsText("Here stands a tree, a castle");

        link(page, "World").click();
        // The files next to the console have such a button too.
        assertThat(page).hasURL(Pattern.compile("/world$"));
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(Pattern.compile("^More for (?!First world)"))).last().click();
        Download download = page.waitForDownload(() -> link(page, "Download").click());
        assertThat(download.suggestedFilename()).startsWith("Hearthwood, today, ").endsWith(".zip");
        try (ZipFile zip = new ZipFile(download.path().toFile())) {
            assertThat(zip.stream().map(ZipEntry::getName)).contains("server.jar", "eula.txt", "world/buildings.txt");
            assertThat(zip.getInputStream(zip.getEntry("world/buildings.txt"))).hasContent("a tree");
        }

        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Scheduled tasks")).click();
        Locator check = page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText("Check that backups"));
        check.getByRole(AriaRole.BUTTON).click();
        assertThat(check).containsText("are fine");
        assertThat(page.getByText("alex took Hearthwood back to an earlier backup")).hasCount(2);
    }

    @Test
    void anAdminDecidesWhoCanJoinAndWhatTheyMayDo() {
        Page page = visitor.signIn("alex", "/servers/new");
        createServer(page, "Meadowbrook");
        link(page, "Players").click();
        assertThat(page.getByText("Nobody can join yet")).isVisible();
        Locator name = page.getByLabel("Add a friend by Minecraft name");
        name.fill("nobody");
        assertThat(page.getByText("Nobody has this name in Minecraft.")).isVisible();
        name.fill("MIKA");
        assertThat(page.getByText("mika found")).isVisible();
        button(page, "Add").click();
        Locator mika = page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText("mika"));
        assertThat(mika).containsText("Not yet");

        page.getByLabel("Role of mika").selectOption("Moderator");
        assertThat(page.getByLabel("Role of mika")).isEnabled();
        page.reload();
        assertThat(page.getByLabel("Role of mika")).hasValue("MODERATOR");

        link(page, "Console and files").click();
        type(page, "join mika");
        link(page, "Players").click();
        assertThat(mika).containsText("Playing now");
        assertThat(page.getByText("Online, 1 playing")).isVisible();
        button(page, "More for mika").click();
        button(page, "Ban").first().click();
        page.getByLabel("Reason").fill("took my iron");
        page.getByLabel("For how long").selectOption("A day");
        button(page, "Ban").last().click();
        assertThat(page.getByText("1 person is banned")).isVisible();
        assertThat(mika).hasCount(0);
        button(page, "Show").click();
        assertThat(page.getByText("“took my iron”")).isVisible();
        assertThat(page.getByText("Until tomorrow, ")).isVisible();
        button(page, "End the ban").click();
        assertThat(mika).containsText("Just now");

        mika.getByRole(AriaRole.BUTTON).filter(new Locator.FilterOptions().setHasText("Remove")).click();
        assertThat(page.getByText("1 person used to join")).isVisible();
        button(page, "Show").click();
        button(page, "Add again").click();
        assertThat(page.getByLabel("Role of mika")).hasValue("PLAYER");
    }

    @Test
    void aSettingIsFoundChangedAndTakenBack() {
        Page page = visitor.signIn("alex", "/servers/new");
        createServer(page, "Riverside");
        link(page, "Settings").click();

        Locator keep = page.getByLabel("Keep your things when you die");
        page.getByLabel("Find a setting").fill("keep items");
        assertThat(page.getByRole(AriaRole.SWITCH)).hasCount(1);
        keep.click();
        assertThat(keep).isChecked();
        page.getByLabel("Find a setting").fill("");
        page.getByText("Hard", new Page.GetByTextOptions().setExact(true)).click();
        assertThat(page.getByText("alex changed “Difficulty” from Easy to Hard")).isVisible();
        assertThat(page.getByText("alex turned on “Keep your things when you die”")).isVisible();
        button(page, "Back to Easy").click();
        assertThat(page.getByText("alex changed “Difficulty” from Hard to Easy")).isVisible();
        assertThat(page.getByLabel("Easy", new Page.GetByLabelOptions().setExact(true))).isChecked();

        name(page).fill("Lakeside");
        name(page).press("Enter");
        assertThat(page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Lakeside"))).isVisible();

        page.getByLabel("Memory", new Page.GetByLabelOptions().setExact(true)).selectOption("3 GB");
        assertThat(page.getByText("“Memory” counts after a restart.")).isVisible();
        // Over a slow connection, the answer arrives after the news that the server is back, and is no longer true.
        page.route("**/restart", route -> {
            APIResponse answer = route.fetch();
            waitUntilOneIsOnline();
            route.fulfill(new Route.FulfillOptions().setResponse(answer));
        });
        page.waitForResponse("**/restart", () -> button(page, "Restart now").click());
        // By the time that another request is over, the page has dealt with that answer.
        page.evaluate("async () => (await fetch('/api/v1/me')).text()");
        waitForState(page, "Online");
        assertThat(page.getByText("“Memory” counts after a restart."))
                .isHidden(new LocatorAssertions.IsHiddenOptions().setTimeout(PATIENCE));
        link(page, "Console and files").click();
        // Chunkyard asks the server for its game rules, which would only be in the way here.
        assertThat(page.getByRole(AriaRole.LOG)).not().containsText("Game rule");
    }

    @Test
    void aServerChangesBetweenWorlds() throws Exception {
        Page page = visitor.signIn("alex", "/servers/new");
        createServer(page, "Oakridge");
        link(page, "Console and files").click();
        type(page, "build a castle");
        link(page, "World").click();

        button(page, "New or uploaded world").click();
        name(page).fill("The north");
        button(page, "Create").click();
        assertThat(page.getByText("“First world” stays exactly as it is")).isVisible();
        button(page, "Switch").last().click();
        assertThat(page.getByText("In use, ")).isVisible();
        assertThat(button(page, "More for First world")).isVisible();
        waitForState(page, "Online");
        link(page, "Console and files").click();
        type(page, "buildings");
        Locator log = page.getByRole(AriaRole.LOG);
        assertThat(log).containsText("Here stands a tree");
        assertThat(log).not().containsText("castle");

        link(page, "World").click();
        button(page, "New or uploaded world").click();
        page.getByText("Upload one").click();
        page.getByLabel("A zip with the world").setInputFiles(new FilePayload("Our island.zip", "application/zip",
                zip("island/level.dat", "island/buildings.txt")));
        button(page, "Upload").click();
        assertThat(page.getByText("Switch to Our island?")).isVisible();
        button(page, "Switch").last().click();
        assertThat(button(page, "More for The north")).isVisible();
        waitForState(page, "Online");
        link(page, "Console and files").click();
        type(page, "buildings");
        assertThat(log).containsText("Here stands island/buildings.txt");

        link(page, "World").click();
        button(page, "More for The north").click();
        button(page, "Delete").click();
        button(page, "Delete").last().click();
        assertThat(page.getByText("Before a world was deleted"))
                .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(PATIENCE));
        assertThat(button(page, "More for The north")).hasCount(0);
        button(page, "New or uploaded world").click();
        page.getByText("Upload one").click();
        page.getByLabel("A zip with the world")
                .setInputFiles(new FilePayload("holiday.zip", "application/zip", zip("beach.jpg")));
        button(page, "Upload").click();
        assertThat(page.getByText("There is no Minecraft world in this zip.").first()).isVisible();
    }

    @Test
    void modsAreTriedOutAndTakenBackIfTheServerDoesNotStart() throws Exception {
        Page page = visitor.signIn("alex", "/servers/new");
        page.getByText("With mods").click();
        name(page).fill("Snowfall");
        page.getByLabel("I accept the Minecraft licence terms").check();
        button(page, "Create and choose mods").click();
        assertThat(heading(page, "No mods yet")).isVisible();
        add(page, "Backpacks");
        assertThat(page.getByText("2 changes count with the next start.")).isVisible();
        assertThat(row(page, "Library")).containsText("Needed by Backpacks");
        button(page, "Start now").click();
        waitForState(page, "Online");
        assertThat(page.getByText("2 changes count")).hasCount(0);
        assertThat(row(page, "Library")).containsText("Friends need it too");
        assertThat(row(page, "Backpacks")).containsText("Up to date");

        String joinPage = page.request().get("/api/v1/servers").text().replaceAll(".*\"joinPage\":\"([^\"]+)\".*", "$1");
        try (Visitor friend = new Visitor(app)) {
            friend.page().navigate(joinPage);
            assertThat(friend.page().getByText("Minecraft 26.4.1 with everything Snowfall needs, in one file.")).isVisible();
            Download pack = friend.page().waitForDownload(() -> link(friend.page(), "Get the pack").click());
            assertThat(pack.suggestedFilename()).isEqualTo("Snowfall.mrpack");
            try (ZipFile zip = new ZipFile(pack.path().toFile())) {
                assertThat(new String(zip.getInputStream(zip.getEntry("modrinth.index.json")).readAllBytes(),
                        StandardCharsets.UTF_8)).contains("mods/backpacks-1.2.jar", "mods/library-1.1.jar", "\"required\"");
            }
        }

        page.getByLabel("Find something new").fill("broken");
        add(page, "Broken");
        button(page, "Restart now").click();
        assertThat(page.getByText("Snowfall did not start with the changes, so it went back to how it was."))
                .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(PATIENCE));
        assertThat(page.getByText("Mod 'Broken' (broken) 1.1 requires any version of glue, which is missing!")).isVisible();
        waitForState(page, "Online");
        button(page, "Leave everything as it is").click();
        assertThat(page.getByText("Snowfall did not start")).hasCount(0);
        assertThat(row(page, "Broken")).hasCount(0);

        page.locator("#file").setInputFiles(
                new FilePayload("old.jar", "application/java-archive", StandInCatalog.jar("backpacks", 1)));
        assertThat(row(page, "Backpacks")).containsText("Gets 1.1");
        button(page, "Restart now").click();
        assertThat(row(page, "Backpacks")).not().containsText("Gets 1.1",
                new LocatorAssertions.ContainsTextOptions().setTimeout(PATIENCE));
        waitForState(page, "Online");
        link(page, "Scheduled tasks").click();
        Locator look = page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText("Look for updates"))
                .filter(new Locator.FilterOptions().setHasText("Snowfall"));
        look.getByRole(AriaRole.BUTTON).click();
        assertThat(look).containsText("Found 1");
        link(page, "Servers").first().click();
        page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText("Snowfall has an update."))
                .getByRole(AriaRole.LINK).click();
        assertThat(heading(page, "3 mods 1 has an update")).hasCount(0);
        assertThat(heading(page, "2 mods 1 has an update")).isVisible();
        button(page, "More for Backpacks").click();
        button(page, "What is new").click();
        assertThat(page.getByText("• Bigger backpacks")).isVisible();
        button(page, "Update").last().click();
        assertThat(row(page, "Backpacks")).containsText("Gets 1.2");
        button(page, "Undo").click();
        assertThat(row(page, "Backpacks")).containsText("Update ready");
        assertThat(page.request().get("/api/v1/catalog/mods/maps/picture").status()).isEqualTo(404);
    }

    @Test
    void aServerMovesToANewerMinecraftAndBack() {
        Page page = visitor.signIn("alex", "/");
        APIResponse created = page.request().post("/api/v1/servers", RequestOptions.create().setData(Map.of(
                "name", "Pinewood", "kind", "FABRIC", "version", "26.4", "start", false, "licenceAccepted", true)));
        String server = "/servers/" + created.text().replaceAll(".*?\"id\":\"([^\"]+)\".*", "$1");
        page.navigate(server + "/mods");
        add(page, "Backpacks");
        add(page, "Maps");
        button(page, "Start now").click();
        waitForState(page, "Online");

        link(page, "Overview").click();
        assertThat(page.getByText("Friends need Minecraft 26.4.")).isVisible();
        link(page, "Waiting for 1 mod").click();
        assertThat(heading(page, "Not yet. One mod is missing for 26.4.1.")).isVisible();
        assertThat(row(page, "Maps")).containsText("No version for 26.4.1 yet");
        assertThat(row(page, "2 other mods")).containsText("Ready");
        link(page, "Servers").first().click();
        page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions()
                .setHasText("Minecraft 26.4.1 is out. Pinewood is waiting for 1 mod.")).getByRole(AriaRole.LINK).click();
        button(page, "Upgrade without it").click();
        assertThat(page.getByText("Maps is turned off until there is a version for it.")).isVisible();
        button(page, "Upgrade").click();
        assertThat(heading(page, "Pinewood has the newest Minecraft."))
                .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(PATIENCE));
        waitForState(page, "Online");
        link(page, "Mods").click();
        assertThat(row(page, "Maps")).containsText("Waits for a version for 26.4.1");

        link(page, "Overview").click();
        link(page, "Undo the upgrade").click();
        assertThat(page.getByText("alex moved it from 26.4 to 26.4.1")).isVisible();
        button(page, "Undo the upgrade").click();
        assertThat(page.getByText("Nobody has played since then, so nothing gets lost.")).isVisible();
        button(page, "Go back").click();
        assertThat(heading(page, "Not yet. One mod is missing for 26.4.1."))
                .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(PATIENCE));
        waitForState(page, "Online");

        link(page, "Mods").click();
        assertThat(row(page, "Maps")).containsText("Up to date");
        page.getByLabel("Find something new").fill("glass");
        add(page, "Glass");
        page.navigate(server + "/upgrade");
        button(page, "Upgrade without it").click();
        button(page, "Upgrade").click();
        assertThat(page.getByText("Pinewood did not start on 26.4.1, so it went back to 26.4."))
                .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(PATIENCE));
        waitForState(page, "Online");
        button(page, "Alright").click();
        assertThat(page.getByText("Chunkyard does not remind you of 26.4.1.")).isVisible();
        assertThat(page.getByText("Pinewood did not start")).hasCount(0);
        link(page, "World").click();
        assertThat(page.getByText("Before the upgrade from 26.4")).hasCount(2);
    }

    private static void add(Page page, String mod) {
        Locator offer = page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText("About "
                + mod.toLowerCase(Locale.ROOT)));
        offer.getByRole(AriaRole.BUTTON).click();
        assertThat(offer).containsText("Added");
    }

    private static Locator row(Page page, String text) {
        return page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHas(
                page.getByRole(AriaRole.ROWHEADER).filter(new Locator.FilterOptions().setHasText(text)))).first();
    }

    private static Locator heading(Page page, String text) {
        return page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName(text).setExact(true).setLevel(1));
    }

    @Test
    void aServerIsMadeFromAModpackAndFollowsIt() throws Exception {
        modpacks.reset();
        Page page = visitor.signIn("alex", "/servers/new");
        page.getByText("A ready-made adventure.").click();
        assertThat(heading(page, "Pick a modpack")).isVisible();
        page.getByText("Magic", new Page.GetByTextOptions().setExact(true)).click();
        assertThat(page.getByText("Nothing fits that. Try another word.")).isVisible();
        page.getByText("All", new Page.GetByTextOptions().setExact(true)).click();
        page.getByRole(AriaRole.SEARCHBOX, new Page.GetByRoleOptions().setName("Search")).fill("sky");
        assertThat(page.getByRole(AriaRole.ARTICLE)).hasCount(1);
        assertThat(page.getByRole(AriaRole.ARTICLE)).containsText("Minecraft 26.4, needs about 4 GB");
        link(page, "Use this pack").click();
        assertThat(name(page)).hasValue("Skyforge");
        assertThat(page.getByText("26.4, as the pack needs it")).isVisible();
        createServer(page, "Cloudhome");

        link(page, "Mods").click();
        assertThat(page.getByText("2 mods are part of this pack")).isVisible();
        assertThat(page.getByText("The server goes without Shaders, because that only does something in the game")).isVisible();
        assertThat(row(page, "Backpacks")).containsText("Part of the modpack");
        String joinPage = page.request().get("/api/v1/servers").text().replaceAll(".*\"joinPage\":\"([^\"]+)\".*", "$1");
        try (Visitor friend = new Visitor(app)) {
            friend.page().navigate(joinPage);
            assertThat(friend.page().getByText("This server plays Skyforge. You need exactly version 1.1.")).isVisible();
            assertThat(link(friend.page(), "Get the pack")).hasAttribute("href", "https://packs.example.com/skyforge/1");

            page.locator("#file").setInputFiles(
                    new FilePayload("tools.jar", "application/java-archive", StandInCatalog.jar("tools", 1)));
            assertThat(row(page, "My tools")).isVisible();
            button(page, "Restart now").click();
            assertThat(page.getByText("1 change counts"))
                    .hasCount(0, new LocatorAssertions.HasCountOptions().setTimeout(PATIENCE));
            waitForState(page, "Online");
            friend.page().reload();
            assertThat(friend.page().getByText("Someone has added My tools, which is in the file as well.")).isVisible();
            Download pack = friend.page().waitForDownload(() -> link(friend.page(), "Get the pack").click());
            try (ZipFile zip = new ZipFile(pack.path().toFile())) {
                assertThat(zip.stream().map(ZipEntry::getName)).contains("overrides/config/skyforge.toml",
                        "client-overrides/mods/tools.jar");
                assertThat(new String(zip.getInputStream(zip.getEntry("modrinth.index.json")).readAllBytes(),
                        StandardCharsets.UTF_8)).contains("mods/backpacks-1.1.jar", "mods/shaders-1.1.jar");
            }
        }

        modpacks.publish();
        link(page, "Scheduled tasks").click();
        Locator look = page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText("Look for updates"))
                .filter(new Locator.FilterOptions().setHasText("Cloudhome"));
        look.getByRole(AriaRole.BUTTON).click();
        assertThat(look).containsText("Found 1");
        link(page, "Servers").first().click();
        page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions()
                .setHasText("Version 1.2 of the modpack on Cloudhome is out.")).getByRole(AriaRole.LINK).click();
        button(page, "What is new").click();
        assertThat(page.getByText("• Bigger islands")).isVisible();
        button(page, "Close").click();
        button(page, "Update to 1.2").click();
        assertThat(page.getByText("From then on, friends need version 1.2 of the pack as well.")).isVisible();
        button(page, "Update").click();
        assertThat(page.getByText("alex updated it from 1.1")).isVisible(
                new LocatorAssertions.IsVisibleOptions().setTimeout(PATIENCE));
        waitForState(page, "Online");
        assertThat(row(page, "Backpacks")).containsText("1.2");
        assertThat(row(page, "My tools")).isVisible();
        button(page, "Undo the update").click();
        button(page, "Go back").click();
        assertThat(button(page, "Update to 1.2")).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(PATIENCE));
        waitForState(page, "Online");
        assertThat(row(page, "Backpacks")).containsText("1.1");
    }

    @Test
    void whatAnAuthorDoesNotLetOthersDownloadIsBroughtByHand() {
        Page page = visitor.signIn("alex", "/modpacks");
        page.getByRole(AriaRole.ARTICLE).filter(new Locator.FilterOptions().setHasText("Handmade"))
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Use this pack")).click();
        page.getByLabel("I accept the Minecraft licence terms").check();
        assertThat(page.getByText("One file has to come from you. The next page shows which.")).isVisible();
        button(page, "Create and get the files").click();

        assertThat(link(page, "maps-1.1.jar")).hasAttribute("href", "https://example.com/maps");
        Locator files = page.getByLabel("Choose what you downloaded");
        files.setInputFiles(
                new FilePayload("maps-1.1.jar", "application/java-archive", StandInCatalog.jar("glass", 1)));
        assertThat(page.getByText("The modpack does not need this file")).isVisible();
        files.setInputFiles(
                new FilePayload("maps (1).jar", "application/java-archive", StandInCatalog.jar("maps", 1)));
        button(page, "Start now").click();
        waitForState(page, "Online");
        assertThat(row(page, "Maps")).containsText("Part of the modpack");
    }

    @Test
    void curseForgeIsThereForWhoeverHasAKey() throws Exception {
        modpacks.reset();
        Page page = visitor.signIn("alex", "/settings");
        assertThat(page.getByText("Needs a key of your own, which is free.")).isVisible();
        button(page, "Connect").click();
        page.getByLabel("Your key").fill("a wrong one");
        button(page, "Connect").last().click();
        assertThat(page.getByText("CurseForge does not accept this key.")).isVisible();
        page.getByLabel("Your key").fill(StandInCurseForge.KEY);
        button(page, "Connect").last().click();
        assertThat(page.getByText("Your key is stored safely and never shown again.")).isVisible();
        assertThat(page.request().get("/api/v1/mod-sources").text()).doesNotContain(StandInCurseForge.KEY);
        try (Connection connection = database.getConnection();
                ResultSet stored = connection.createStatement()
                        .executeQuery("select value from setting where name = 'curseforge-key'")) {
            assertThat(stored.next()).isTrue();
            assertThat(stored.getString(1)).isNotEmpty().doesNotContain(StandInCurseForge.KEY);
        }

        APIResponse created = page.request().post("/api/v1/servers", RequestOptions.create().setData(Map.of(
                "name", "Lakeview", "kind", "FABRIC", "version", "26.4", "start", false, "licenceAccepted", true)));
        page.navigate("/servers/" + created.text().replaceAll(".*?\"id\":\"([^\"]+)\".*", "$1") + "/mods");
        page.getByText("CurseForge", new Page.GetByTextOptions().setExact(true)).click();
        Locator lanterns = page.getByRole(AriaRole.LISTITEM)
                .filter(new Locator.FilterOptions().setHasText("About lanterns"));
        lanterns.getByRole(AriaRole.BUTTON).click();
        assertThat(page.getByText("Get Lanterns yourself")).isVisible();
        assertThat(link(page, "fireflies-1.1.jar")).hasAttribute("href", "https://example.com/fireflies");
        Locator files = page.getByLabel("Choose what you downloaded");
        files.setInputFiles(new FilePayload("a.jar", "application/java-archive", StandInCatalog.jar("glass", 1)));
        assertThat(page.getByText("This is another file.")).isVisible();
        files.setInputFiles(new FilePayload("b.jar", "application/java-archive", StandInCatalog.jar("fireflies", 1)));
        assertThat(row(page, "My lanterns")).isVisible();
        assertThat(row(page, "My fireflies")).containsText("Needed by My lanterns");
        button(page, "Start now").click();
        waitForState(page, "Online");
        String joinPage = page.request().get("/api/v1/servers").text().replaceAll(".*\"joinPage\":\"([^\"]+)\".*", "$1");
        try (Visitor friend = new Visitor(app)) {
            friend.page().navigate(joinPage);
            assertThat(link(friend.page(), "My fireflies"))
                    .hasAttribute("href", "https://www.curseforge.com/projects/200");
            Download pack = friend.page().waitForDownload(() -> link(friend.page(), "Get the pack").click());
            try (ZipFile zip = new ZipFile(pack.path().toFile())) {
                assertThat(zip.stream().map(ZipEntry::getName)).contains("client-overrides/mods/lanterns-1.1.jar")
                        .doesNotContain("client-overrides/mods/fireflies-1.1.jar");
            }
        }

        page.navigate("/modpacks");
        page.getByText("CurseForge", new Page.GetByTextOptions().setExact(true)).click();
        assertThat(page.getByRole(AriaRole.ARTICLE)).hasCount(1);
        link(page, "Use this pack").click();
        createServer(page, "Cloudhome");
        page.navigate(link(page, "Open join page").getAttribute("href"));
        assertThat(link(page, "Get the pack")).hasAttribute("href",
                "curseforge://install?addonId=skyforge&fileId=skyforge-1");
        assertThat(page.getByText("This server plays Skyforge. You need exactly version 1.1.")).isVisible();

        page.navigate("/settings");
        button(page, "Disconnect").first().click();
        button(page, "Disconnect").last().click();
        assertThat(page.getByText("Needs a key of your own, which is free.")).isVisible();
        page.navigate("/modpacks");
        assertThat(heading(page, "Pick a modpack")).isVisible();
        assertThat(page.getByText("CurseForge", new Page.GetByTextOptions().setExact(true))).hasCount(0);
    }

    @Test
    void aConfigFileIsChangedWithoutBreakingIt() {
        Page page = visitor.signIn("alex", "/servers/new");
        page.getByText("With plugins").click();
        assertThat(page.getByText("26.4, the newest that is ready for this")).isVisible();
        createServer(page, "Harbour");
        link(page, "Plugins").click();
        assertThat(heading(page, "No plugins yet")).isVisible();

        link(page, "Console and files").click();
        page.locator("aside input[type=file]").setInputFiles(
                new FilePayload("homes.yml", "text/yaml", "homes: 3\n".getBytes(StandardCharsets.UTF_8)));
        button(page, "Show everything").click();
        Locator homes = page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText("homes.yml"));
        homes.getByRole(AriaRole.BUTTON).filter(new Locator.FilterOptions().setHasText("Edit")).click();
        Locator text = page.getByLabel("Text in homes.yml");
        assertThat(text).hasValue("homes: 3\n");
        text.fill("homes: 5\n  broken: [");
        button(page, "Save").click();
        assertThat(page.getByText("The server could not read this anymore. Look at line 2.")).isVisible();
        text.fill("homes: 5\n");
        button(page, "Save").click();
        assertThat(page.getByText("Saved.")).isVisible();
        page.getByLabel("Bring back").selectOption(new SelectOption().setIndex(1));
        assertThat(text).hasValue("homes: 3\n");
        button(page, "Save").click();
        assertThat(page.getByText("Saved.")).isVisible();
        button(page, "Close").click();
        assertThat(page.getByRole(AriaRole.LOG)).isVisible();

        page.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText("server.properties"))
                .getByRole(AriaRole.BUTTON).first().click();
        text = page.getByLabel("Text in server.properties");
        assertThat(text).hasValue(Pattern.compile("motd=Harbour"));
        assertThat(text).not().hasValue(Pattern.compile("management-server-secret"));
        text.fill("motd=Come in\n");
        button(page, "Save").click();
        assertThat(page.getByText("Saved.")).isVisible();
        link(page, "Settings").click();
        assertThat(page.getByText("“Message in the list of servers” counts after a restart.")).isVisible();
    }

    /** Every file says its own name. */
    private static byte[] zip(String... names) throws IOException {
        var zipped = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(zipped)) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(name.getBytes(StandardCharsets.UTF_8));
            }
        }
        return zipped.toByteArray();
    }

    private static void createServer(Page page, String name) {
        name(page).fill(name);
        page.getByLabel("I accept the Minecraft licence terms").check();
        button(page, "Create and start").click();
        waitForState(page, "Online");
    }

    @Test
    void whoeverIsNoAdminDoesNotEvenSeeThatThereAreServers() {
        Page alex = visitor.signIn("alex", "/");
        APIResponse created = alex.request().post("/api/v1/servers",
                RequestOptions.create().setData(Map.of("name", "Secret", "licenceAccepted", true)));
        assertThat(created.status()).as(created.text()).isEqualTo(200);
        String id = created.text().replaceAll(".*?\"id\":\"([^\"]+)\".*", "$1");

        try (Visitor other = new Visitor(app)) {
            Page robin = other.signIn("robin", "/");
            assertThat(robin.getByText("As soon as someone gives you access")).isVisible();
            assertThat(link(robin, "New server")).hasCount(0);
            for (String action : List.of("start", "stop", "restart")) {
                assertThat(robin.request().post("/api/v1/servers/" + id + "/" + action).text()).contains("admin_only");
            }
            assertThat(robin.request().get("/api/v1/servers/" + id).text()).contains("admin_only");
            assertThat(robin.request().get("/api/v1/events?console=" + id).status()).isEqualTo(403);
            assertThat(robin.request().get("/api/v1/servers/" + id + "/backups").text()).contains("admin_only");
            assertThat(robin.request().post("/api/v1/servers/" + id + "/backups").text()).contains("admin_only");
            assertThat(robin.request().post("/api/v1/servers/" + id + "/upgrades/undo").text()).contains("admin_only");
            assertThat(robin.request().post("/api/v1/servers/" + id + "/modpack/update").text()).contains("admin_only");
            assertThat(robin.request().get("/api/v1/mod-sources").text()).contains("admin_only");
            assertThat(robin.request().delete("/api/v1/mod-sources/CURSEFORGE/key").text()).contains("admin_only");
            for (String path : List.of("", "/MODRINTH/skyforge", "/MODRINTH/skyforge/picture")) {
                assertThat(robin.request().get("/api/v1/catalog/modpacks" + path).text()).contains("admin_only");
            }
            for (String part : List.of("modpack", "modpack/update", "modpack/update/news", "upgrades", "upgrades/26.4.1", "players", "settings", "settings/changes", "worlds", "mods", "mods/search",
                    "files", "files/text?path=server.properties", "files/download?path=server.properties")) {
                assertThat(robin.request().get("/api/v1/servers/" + id + "/" + part).text()).contains("admin_only");
            }
            for (String list : List.of("scheduled-tasks", "jobs", "attention")) {
                assertThat(robin.request().get("/api/v1/" + list).text()).isEqualTo("[]");
            }
        }
    }

    @Test
    void aWishThatCannotWorkIsExplained() {
        Page page = visitor.signIn("alex", "/");

        APIResponse answer = page.request().post("/api/v1/servers",
                RequestOptions.create().setData(Map.of("name", "One")));

        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.text()).contains("licence_not_accepted", "Accept the Minecraft licence terms first.");

        APIResponse nonsense = page.request().post("/api/v1/servers",
                RequestOptions.create().setData(Map.of("name", "One", "memory", "lots")));

        assertThat(nonsense.status()).isEqualTo(400);
        assertThat(nonsense.text()).contains("bad_request");
    }

    private static void type(Page page, String command) {
        page.getByLabel("Command").fill(command);
        button(page, "Send").click();
    }

    private static void waitForState(Page page, String state) {
        try {
            assertThat(page.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions().setHasText(state)))
                    .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(PATIENCE));
        } catch (AssertionError e) {
            throw new AssertionError("Instead of \"" + state + "\", the page says:\n" + page.locator("body").innerText(), e);
        }
    }

    /** Only the one that can be seen, as there are others in the dialogs. */
    private static Locator name(Page page) {
        return page.getByRole(AriaRole.TEXTBOX, new Page.GetByRoleOptions().setName("Name").setExact(true));
    }

    private static Locator link(Page page, String name) {
        return page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
    }
}
