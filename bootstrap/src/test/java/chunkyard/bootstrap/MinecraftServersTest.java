package chunkyard.bootstrap;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import jakarta.inject.Inject;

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
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.RequestOptions;

import chunkyard.core.account.AccountId;
import chunkyard.core.account.Actor;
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

    private Visitor visitor;

    @BeforeEach
    void openBrowser() {
        visitor = new Visitor(app);
    }

    @AfterEach
    void cleanUp() throws IOException {
        visitor.close();
        var config = DefaultDockerClientConfig.createDefaultConfigBuilder().build();
        try (var docker = DockerClientImpl.getInstance(config,
                new ApacheDockerHttpClient.Builder().dockerHost(config.getDockerHost()).build())) {
            for (var now : viewServers.all(new Actor(new AccountId(new UUID(0, 0)), "clean-up", true))) {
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

    @Test
    void aServerFromItsFirstClickToTheEnd() throws Exception {
        Page page = visitor.signIn("alex", "/");
        link(page, "New server").click();
        page.getByLabel("Name", new Page.GetByLabelOptions().setExact(true)).fill("Frostbite");
        button(page, "Create and start").click();
        assertThat(page).hasURL(Pattern.compile("/servers/new$"));
        page.getByLabel("I accept the Minecraft licence terms").check();
        button(page, "Create and start").click();

        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setLevel(1))).hasText("Frostbite 26.4.1");
        waitForState(page, "Online");
        String[] address = page.locator(".address > span").first().textContent().split(":");
        assertThat(address[0]).isEqualTo("localhost");
        new Socket("localhost", address.length > 1 ? Integer.parseInt(address[1]) : 25565).close();

        link(page, "Console").click();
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
        String joinPage = link(page, "Open join page").getAttribute("href");
        try (Visitor friend = new Visitor(app)) {
            friend.page().navigate(joinPage);
            assertThat(friend.page().getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setLevel(1)))
                    .hasText("Join Frostbite");
            assertThat(friend.page().getByText("1 playing now")).isVisible();
            assertThat(friend.page().getByText("Send alex your Minecraft name.")).isVisible();

            friend.page().navigate("/join/made-up");
            assertThat(friend.page().getByText("This link does not work anymore.")).isVisible();
        }

        link(page, "Console").click();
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
                .containsText("Nobody is playing");
    }

    @Test
    void aWorldGoesBackAndForthInTime() throws Exception {
        Page page = visitor.signIn("alex", "/servers/new");
        page.getByLabel("Name", new Page.GetByLabelOptions().setExact(true)).fill("Hearthwood");
        page.getByLabel("I accept the Minecraft licence terms").check();
        button(page, "Create and start").click();
        waitForState(page, "Online");

        link(page, "World").click();
        assertThat(page.getByText("No backups yet")).isVisible();
        button(page, "Back up now").click();
        Locator backups = page.getByRole(AriaRole.LISTITEM);
        assertThat(backups).hasCount(1);
        assertThat(backups.first()).containsText("Made by alex");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(Pattern.compile("^More for"))).click();
        button(page, "Keep forever").click();
        page.getByLabel("Name", new Page.GetByLabelOptions().setExact(true)).fill("Before the castle");
        button(page, "Keep it").first().click();
        assertThat(backups.first()).containsText("Before the castle");
        assertThat(backups.first()).containsText("Kept forever");

        link(page, "Console").click();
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
        link(page, "Console").click();
        type(page, "buildings");
        assertThat(log).containsText("Here stands a tree");
        assertThat(log).not().containsText("castle");

        link(page, "World").click();
        assertThat(backups).hasCount(2);
        button(page, "Undo").click();
        button(page, "Go back").click();
        assertThat(backups).hasCount(3, new LocatorAssertions.HasCountOptions().setTimeout(PATIENCE));
        waitForState(page, "Online");
        link(page, "Console").click();
        type(page, "buildings");
        assertThat(log).containsText("Here stands a tree, a castle");

        link(page, "World").click();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(Pattern.compile("^More for"))).last().click();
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
        assertThat(page.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions().setHasText(state)))
                .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(PATIENCE));
    }

    private static Locator link(Page page, String name) {
        return page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
    }
}
