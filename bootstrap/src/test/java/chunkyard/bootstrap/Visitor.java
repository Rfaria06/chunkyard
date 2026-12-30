package chunkyard.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.Cookie;

/** Somebody with a browser. The people they can sign in as come from dev-realm.json, and their password is their name. */
final class Visitor implements AutoCloseable {

    /** In milliseconds. Costs nothing if everything works, and the computers of GitHub are sometimes very busy. */
    private static final double PATIENCE = 30_000;

    static {
        PlaywrightAssertions.setDefaultAssertionTimeout(PATIENCE);
    }

    private final Playwright playwright = Playwright.create();
    private final Browser browser = playwright.chromium().launch();
    private final BrowserContext context;
    private final Page page;
    private final List<String> problems = new ArrayList<>();

    Visitor(URI app) {
        context = browser.newContext(new Browser.NewContextOptions().setBaseURL(app.toString()));
        context.setDefaultTimeout(PATIENCE);
        page = context.newPage();
        page.onPageError(problems::add);
        page.onConsoleMessage(message -> {
            // The app has to cope with what it does not get, so that alone is no reason to complain.
            if (message.type().equals("error") && !message.text().startsWith("Failed to load resource")) {
                problems.add(message.text() + " (" + message.location() + ")");
            }
        });
    }

    Page page() {
        return page;
    }

    Page signIn(String name, String path) {
        page.navigate(path);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Sign in")).click();
        page.locator("#username").fill(name);
        page.locator("#password").fill(name);
        page.locator("#kc-login").click();
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Your account, " + name)).waitFor();
        return page;
    }

    Cookie sessionCookie() {
        List<Cookie> cookies = context.cookies().stream().filter(cookie -> cookie.name.equals("q_session")).toList();
        return cookies.getFirst();
    }

    /** Fails if the browser complained about something, which nobody sees who only looks at the page. */
    @Override
    public void close() {
        playwright.close();
        assertThat(problems).as("What the browser complained about").isEmpty();
    }
}
