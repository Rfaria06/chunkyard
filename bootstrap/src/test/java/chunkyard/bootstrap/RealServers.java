package chunkyard.bootstrap;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientImpl;
import com.github.dockerjava.httpclient5.ApacheDockerHttpClient;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.options.AriaRole;

import io.quarkus.test.common.http.TestHTTPResource;

import chunkyard.core.account.AccountId;
import chunkyard.core.account.Actor;
import chunkyard.core.server.ControlServer;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.ViewServers;

/** What tests have in common that create servers in the Docker of this computer and look at them in a browser. */
abstract class RealServers {

    /** The first server may have to wait until Docker has downloaded Java. */
    static final double PATIENCE = 120_000;

    @TestHTTPResource
    URI app;

    @Inject
    ViewServers viewServers;

    @Inject
    ControlServer controlServer;

    Visitor visitor;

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

    void waitUntilOneIsOnline() {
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

    static Locator row(Page page, String text) {
        return page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHas(
                page.getByRole(AriaRole.ROWHEADER).filter(new Locator.FilterOptions().setHasText(text)))).first();
    }

    static Locator heading(Page page, String text) {
        return page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName(text).setExact(true).setLevel(1));
    }

    /** Every file says its own name. */
    static byte[] zip(String... names) throws IOException {
        var zipped = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(zipped)) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(name.getBytes(StandardCharsets.UTF_8));
            }
        }
        return zipped.toByteArray();
    }

    static void createServer(Page page, String name) {
        name(page).fill(name);
        page.getByLabel("I accept the Minecraft licence terms").check();
        button(page, "Create and start").click();
        waitForState(page, "Online");
    }

    static void type(Page page, String command) {
        page.getByLabel("Command").fill(command);
        button(page, "Send").click();
    }

    static void waitForState(Page page, String state) {
        try {
            assertThat(page.getByRole(AriaRole.STATUS).filter(new Locator.FilterOptions().setHasText(state)))
                    .isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(PATIENCE));
        } catch (AssertionError e) {
            throw new AssertionError("Instead of \"" + state + "\", the page says:\n" + page.locator("body").innerText(), e);
        }
    }

    /** Only the one that can be seen, as there are others in the dialogs. */
    static Locator name(Page page) {
        return page.getByRole(AriaRole.TEXTBOX, new Page.GetByRoleOptions().setName("Name").setExact(true));
    }

    static Locator link(Page page, String name) {
        return page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
    }
}
