package chunkyard.bootstrap;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.FilePayload;
import com.microsoft.playwright.options.RequestOptions;

/** What happens around playing: friends who help, and servers that come and go. */
@QuarkusTest
class PhasesTest extends RealServers {

    @Test
    void aFriendHelpsOnOneServer() {
        Page alex = visitor.signIn("alex", "/servers/new");
        createServer(alex, "Moonbase");
        alex.request().post("/api/v1/servers", RequestOptions.create()
                .setData(Map.of("name", "Secret", "start", false, "licenceAccepted", true)));
        try (Visitor other = new Visitor(app)) {
            Page robin = other.signIn("robin", "/");
            assertThat(robin.getByText("As soon as someone gives you access to a server, it shows up here.")).isVisible();

            link(alex, "Friends").click();
            Locator person = alex.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText("robin"));
            assertThat(person).containsText("Does not help");
            person.getByRole(AriaRole.BUTTON).click();
            alex.getByRole(AriaRole.CHECKBOX, new Page.GetByRoleOptions().setName("Moonbase")).check();
            button(alex, "Save").click();
            assertThat(person).containsText("Helps on Moonbase");

            // Without loading the page again.
            robin.getByRole(AriaRole.ARTICLE).getByRole(AriaRole.LINK).click();
            assertThat(link(robin, "Secret")).hasCount(0);
            link(robin, "Players").click();
            robin.getByLabel("Add a friend by Minecraft name").fill("mika");
            button(robin, "Add").click();
            assertThat(row(robin, "mika")).isVisible();
            link(robin, "Console").click();
            assertThat(robin.getByRole(AriaRole.LOG)).containsText("Done (0.123s)!");
            type(robin, "join mika");
            assertThat(robin.getByRole(AriaRole.LOG)).containsText("mika joined the game");
            assertThat(robin.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("Files"))).hasCount(0);
            link(robin, "Settings").click();
            assertThat(robin.getByText("Only an admin can change these.")).isVisible();
            assertThat(robin.getByLabel("Players can hurt each other")).isDisabled();
            link(robin, "World").click();
            assertThat(heading(robin, "No backups yet")).isVisible();
            assertThat(button(robin, "Back up now")).hasCount(0);
            link(robin, "Friends").click();
            assertThat(row(robin, "mika")).containsText("Playing now");
            assertThat(robin.getByText("Who can help you")).hasCount(0);
            link(robin, "Activity").click();
            assertThat(robin.getByText("robin let mika join")).isVisible();
            assertThat(robin.getByText("Secret")).hasCount(0);
            helpersCannot(robin, idOf(alex, "Moonbase"));

            link(alex, "Activity").click();
            alex.getByLabel("Who").selectOption("robin");
            assertThat(alex.getByText("robin typed “join mika” into the console")).isVisible();
            assertThat(alex.getByText("alex created the server")).hasCount(0);
            alex.getByLabel("Who").selectOption("Everyone");
            button(alex, "Undo: alex made robin a helper").click();
            assertThat(alex.getByText("alex made robin a helper no more")).isVisible();
            link(robin, "Servers").first().click();
            assertThat(robin.getByText("As soon as someone gives you access to a server, it shows up here.")).isVisible();
        }
    }

    private static void helpersCannot(Page robin, String id) {
        String server = "/api/v1/servers/" + id;
        for (String part : List.of("/backups", "/archive", "/join-link", "/mods/update", "/worlds/upload")) {
            assertThat(robin.request().post(server + part,
                    RequestOptions.create().setHeader("Content-Type", "application/zip")).text()).as(part)
                    .contains("admin_only");
        }
        for (String part : List.of("/files", "/files/text?path=server.properties", "/files/download?path=ops.json",
                "/upgrades/26.4.1")) {
            assertThat(robin.request().get(server + part).text()).as(part).contains("admin_only");
        }
        assertThat(robin.request().delete(server).text()).contains("admin_only");
        assertThat(robin.request().put(server + "/settings/PVP",
                RequestOptions.create().setData(Map.of("value", "false"))).text()).contains("admin_only");
        assertThat(robin.request().get("/api/v1/access").text()).contains("admin_only");
        assertThat(robin.request().get("/api/v1/archive").text()).isEqualTo("[]");
        assertThat(robin.request().get(server + "/files/download?path=logs/latest.log").status()).isIn(200, 404);
    }

    @Test
    void aServerGoesIntoTheArchiveAndComesBack() {
        Page page = visitor.signIn("alex", "/servers/new");
        createServer(page, "Summer");
        link(page, "Console and files").click();
        type(page, "build a castle");
        assertThat(page.getByRole(AriaRole.LOG)).containsText("castle");
        link(page, "Settings").click();
        button(page, "Archive").click();
        assertThat(page.getByText("Backups you have named stay as well.")).isVisible();
        button(page, "Archive").last().click();

        Locator archived = page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Summer"));
        assertThat(archived).containsText("Its world is safe and can come back any time.",
                new LocatorAssertions.ContainsTextOptions().setTimeout(PATIENCE));
        Locator server = page.getByRole(AriaRole.ARTICLE).filter(new Locator.FilterOptions().setHasText("Summer"));
        assertThat(server).hasCount(0);
        archived.getByRole(AriaRole.BUTTON).first().click();
        assertThat(archived).hasCount(0, new LocatorAssertions.HasCountOptions().setTimeout(PATIENCE));
        server.getByRole(AriaRole.LINK).click();
        assertThat(heading(page, "Summer 26.4.1")).isVisible();
        waitForState(page, "Off");
        button(page, "Start").click();
        waitForState(page, "Online");
        assertThat(page.getByText("alex brought the server back")).isVisible();
        link(page, "Console and files").click();
        type(page, "buildings");
        assertThat(page.getByRole(AriaRole.LOG)).containsText("Here stands a tree, a castle");

        link(page, "Settings").click();
        button(page, "Delete").click();
        assertThat(button(page, "Delete for good")).isDisabled();
        page.getByLabel("Type “Summer” to delete it").fill("Summer");
        button(page, "Delete for good").click();
        assertThat(page).hasURL(Pattern.compile("/$"));
        assertThat(server).hasCount(0, new LocatorAssertions.HasCountOptions().setTimeout(PATIENCE));
        assertThat(archived).hasCount(0);
        link(page, "Activity").click();
        assertThat(page.getByText("alex deleted the server")).isVisible();
    }

    @Test
    void aServerMovesInFromSomewhereElse() throws Exception {
        Page page = visitor.signIn("alex", "/servers/new");
        link(page, "Import a server").click();
        Locator file = page.locator("input[type=file]");
        file.setInputFiles(new FilePayload("holiday.zip", "application/zip", zip("beach.jpg")));
        assertThat(page.getByText("There is neither a Minecraft server nor a world in this zip.")).isVisible();
        file.setInputFiles(new FilePayload("Old island.zip", "application/zip", zip("island/server.properties",
                "island/server.jar", "island/world/level.dat", "island/world/buildings.txt", "island/logs/latest.log")));

        assertThat(page.getByText("Found a server")).isVisible();
        assertThat(page.getByText("1 world")).isVisible();
        assertThat(name(page)).hasValue("Old island");
        page.getByLabel("I accept the Minecraft licence terms").check();
        button(page, "Import and start").click();
        waitForState(page, "Online");
        assertThat(page.getByText("alex imported the server")).isVisible();
        link(page, "Console and files").click();
        type(page, "buildings");
        assertThat(page.getByRole(AriaRole.LOG)).containsText("Here stands island/world/buildings.txt");
    }

    private static String idOf(Page page, String server) {
        APIResponse servers = page.request().get("/api/v1/servers");
        return servers.text().replaceAll(".*\"id\":\"([^\"]+)\",\"name\":\"" + server + "\".*", "$1");
    }
}
