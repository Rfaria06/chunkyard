package chunkyard.bootstrap;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class WebAppTest {

    @TestHTTPResource
    URI app;

    @ConfigProperty(name = "quarkus.oidc.auth-server-url")
    URI signInProvider;

    private Visitor visitor;

    @BeforeEach
    void openBrowser() {
        visitor = new Visitor(app);
    }

    @AfterEach
    void closeBrowser() {
        visitor.close();
    }

    @Test
    void signingInLeadsBackToThePageThatWasAskedFor() {
        Page page = visitor.signIn("alex", "/activity");

        assertThat(page).hasURL(Pattern.compile("/activity$"));
        assertThat(heading(page, "Activity")).isVisible();
    }

    @Test
    void aSignInThatTheProviderRefusesIsExplained() throws Exception {
        HttpResponse<String> start = send(request("/login"));
        String state = start.headers().firstValue("Location").orElseThrow().replaceAll(".*[?&]state=([^&]+).*", "$1");
        String stateCookie = start.headers().firstValue("Set-Cookie").orElseThrow().replaceAll(";.*", "");

        HttpResponse<String> refused = send(request("/login?error=access_denied&state=" + state)
                .header("Cookie", stateCookie));
        String explanation = refused.headers().firstValue("Location").orElseThrow();
        assertThat(explanation).contains("/sign-in?error=");

        visitor.page().navigate(explanation);
        assertThat(visitor.page().getByRole(AriaRole.ALERT)).containsText("Signing in did not work.");
    }

    @Test
    void anExpiredSessionIsRenewedWithoutAskingAgain() {
        Page page = visitor.signIn("alex", "/");
        page.context().clearCookies(new BrowserContext.ClearCookiesOptions().setName("q_session"));

        page.navigate("/activity");

        assertThat(heading(page, "Activity")).isVisible();
        assertThat(page).hasURL(Pattern.compile("/activity$"));
    }

    @Test
    void theBrowserNeverHoldsAToken() {
        visitor.signIn("alex", "/");

        assertThat(visitor.sessionCookie().value).matches("[A-Za-z0-9_-]{43}");
        assertThat(visitor.sessionCookie().httpOnly).isTrue();
    }

    @Test
    void signingOutEndsTheSessionForGood() throws Exception {
        Page page = visitor.signIn("alex", "/");
        String copiedCookie = "q_session=" + visitor.sessionCookie().value;
        assertThat(send(request("/api/v1/me").header("Cookie", copiedCookie)).statusCode()).isEqualTo(200);

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Your account, alex")).click();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Sign out")).click();
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Sign in")).waitFor();

        assertThat(send(request("/api/v1/me").header("Cookie", copiedCookie)).statusCode()).isEqualTo(401);
    }

    @Test
    void anAdminSeesHowChunkyardWasSetUp() {
        Page page = visitor.signIn("alex", "/");

        link(page, "Chunkyard settings").click();

        assertThat(page.getByText("Signed in through " + signInProvider.getHost() + ".")).isVisible();
    }

    /** Other tests have made servers, so the page has to believe that there are none. */
    @Test
    void anAdminWithoutServersSeesWhetherEverythingIsThere() {
        visitor.page().route("**/api/v1/servers", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setBody("[]")));
        visitor.page().route("**/api/v1/events*", Route::abort);
        Page page = visitor.signIn("alex", "/");

        assertThat(page.getByText("Welcome, alex. You can start playing.")).isVisible();
        assertThat(page.getByText("Servers can run here")).isVisible();
        assertThat(page.getByText(Pattern.compile("^\\d+ GB memory, .+ free$"))).isVisible();
        assertThat(page.getByText("They are on the same disk. Another one for the backups is safer.")).isVisible();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Show me how")).click();
        assertThat(page.getByText("Send port 25565, as TCP, to this computer.")).isVisible();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Close")).click();
        link(page, "Create the first server").click();
        assertThat(heading(page, "What do you want to play?")).isVisible();
    }

    @Test
    void anyoneElseIsKeptOutOfTheSettings() {
        Page page = visitor.signIn("robin", "/");
        assertThat(link(page, "Friends")).isVisible();
        assertThat(link(page, "Chunkyard settings")).hasCount(0);

        page.navigate("/settings");

        assertThat(page.getByText("Only an admin can do this.")).isVisible();
    }

    @Test
    void everyoneCanGetTheSourceCodeAndTheLicenses() throws Exception {
        Page page = visitor.page();
        page.navigate(app.resolve("/sign-in").toString());

        assertThat(link(page, "Source code")).hasAttribute("href", Pattern.compile("^https://"));
        assertThat(link(page, "Licences")).hasAttribute("href", "/licenses.txt");
        HttpResponse<String> licenses = send(request("/licenses.txt"));
        assertThat(licenses.headers().firstValue("Cache-Control")).contains("no-cache");
        assertThat(licenses.body())
                .contains("GNU AFFERO GENERAL PUBLIC LICENSE", "io.quarkus:quarkus-core", "svelte", "SIL OPEN FONT LICENSE");
    }

    /** As when the network changes, which on Linux happens with every new server on the same computer. */
    @Test
    void whatGetsLostOnTheWayIsLoadedAgain() {
        Page page = visitor.signIn("alex", "/");
        AtomicBoolean gone = new AtomicBoolean(true);
        page.route("**/_app/immutable/**", route -> {
            if (gone.get()) {
                route.abort();
            } else {
                route.resume();
            }
        });
        page.route("**/activity", route -> {
            if (route.request().isNavigationRequest()) {
                gone.set(false);
            }
            route.resume();
        });

        link(page, "Activity").hover();
        page.waitForTimeout(1000);
        assertThat(page).hasURL(Pattern.compile("/$"));
        assertThat(gone).isTrue();
        link(page, "Activity").click();
        assertThat(heading(page, "Activity")).isVisible();
        assertThat(gone).isFalse();

        AtomicBoolean first = new AtomicBoolean(true);
        page.route("**/api/v1/installation", route -> {
            if (first.getAndSet(false)) {
                route.abort();
            } else {
                route.resume();
            }
        });
        link(page, "Chunkyard settings").click();
        assertThat(page.getByText("Signed in through " + signInProvider.getHost() + ".")).isVisible();
        assertThat(first).isFalse();
    }

    @Test
    void theSidebarStaysMinimized() {
        Page page = visitor.signIn("alex", "/");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Minimize the sidebar")).click();

        page.reload();

        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Expand the sidebar"))).isVisible();
    }

    @Test
    void theSearchOpensAPageFromTheKeyboard() {
        Page page = visitor.signIn("alex", "/");

        page.keyboard().press("ControlOrMeta+k");
        page.keyboard().type("sched");
        page.keyboard().press("Enter");

        assertThat(page).hasURL(Pattern.compile("/scheduled-tasks$"));
    }

    @Test
    void theApiAnswersFailuresWithACodeAndASentence() throws Exception {
        HttpResponse<String> noSession = send(request("/api/v1/me"));
        assertThat(noSession.statusCode()).isEqualTo(401);
        assertThat(noSession.body()).isEqualTo("{\"code\":\"not_signed_in\",\"message\":\"Sign in to continue.\"}");

        HttpResponse<String> staleSession = send(request("/api/v1/me").header("Cookie", "q_session=made-up"));
        assertThat(staleSession.statusCode()).isEqualTo(401);
        assertThat(staleSession.body()).contains("not_signed_in");

        HttpResponse<String> unknown = send(request("/api/v1/nothing"));
        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(unknown.body()).contains("not_found");
    }

    @Test
    void anotherWebsiteCannotChangeAnything() throws Exception {
        assertThat(send(request("/api/v1/session").DELETE().header("Sec-Fetch-Site", "cross-site")).body())
                .contains("foreign_origin");
        assertThat(send(request("/api/v1/session").DELETE().header("Origin", "https://evil.example.com")).body())
                .contains("foreign_origin");
        assertThat(send(request("/api/v1/session").DELETE()).statusCode()).isEqualTo(204);
    }

    @Test
    void everyPageOfTheAppCanBeOpenedDirectly() throws Exception {
        HttpResponse<String> page = send(request("/friends"));

        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.headers().firstValue("Content-Type").orElseThrow()).startsWith("text/html");
        assertThat(page.headers().firstValue("Cache-Control")).contains("no-cache");
        assertThat(page.headers().firstValue("X-Frame-Options")).contains("DENY");
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(app.resolve(path));
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request.build(), BodyHandlers.ofString());
        }
    }

    private static Locator heading(Page page, String name) {
        return page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName(name).setExact(true).setLevel(1));
    }

    private static Locator link(Page page, String name) {
        return page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(name));
    }
}
