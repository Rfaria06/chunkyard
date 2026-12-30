package chunkyard.core.account;

import static chunkyard.core.Playground.MIKA;
import static chunkyard.core.Playground.assertRefused;
import static chunkyard.core.Playground.await;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.account.port.Accounts;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.player.ManagePlayers;
import chunkyard.core.player.PlayerBook;
import chunkyard.core.server.LogLine;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerNow;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.ServerWatcher;
import chunkyard.core.server.ViewServers;

class HelpersTest {

    private final Playground ground = new Playground();
    private final OnlyRobin accounts = new OnlyRobin();
    private final ManageHelpers helpers = new ManageHelpers(accounts, ground.access, ground.fleet, ground.diary);
    private final ViewServers view = new ViewServers(ground.fleet, ground.access);
    private final ManagePlayers players = new ManagePlayers(ground.fleet, new PlayerBook(ground.fleet, ground.properties,
            ground.files, ground.notes, ground.control, () -> ground.runtime.now), new Playground.Everybody(), ground.diary,
            () -> ground.runtime.now);

    @AfterEach
    void close() {
        ground.close();
    }

    @Test
    void aHelperLooksAfterTheirServersAndSeesNoOther() {
        ServerId server = ground.stoppedServer("26.4.1");
        ServerId other = ground.stoppedServer("26.4.1");
        assertThat(view.all(ground.robin)).isEmpty();

        assertThat(helpers.set(ground.alex, ground.robin.id(), Set.of(server))).singleElement()
                .extracting(Helper::servers).isEqualTo(Set.of(server));

        Actor robin = robin();
        assertThat(view.all(robin)).extracting(now -> now.server().id()).containsExactly(server);
        ground.controlServer.start(robin, server);
        ground.getOnline(server);
        ground.controlServer.type(robin, server, "time set day");
        assertThat(players.add(robin, server, "mika").players()).hasSize(1);
        ground.controlServer.stop(robin, server);
        await(() -> ground.state(server) == ServerState.OFF);
        for (ServerId hidden : List.of(other, new ServerId(UUID.randomUUID()))) {
            assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> view.one(robin, hidden));
            assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> ground.controlServer.start(robin, hidden));
            assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> players.add(robin, hidden, "mika"));
            assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> players.ban(robin, hidden, MIKA.id(), "", Optional.empty()));
        }
        assertRefused(ErrorCode.ADMIN_ONLY, () -> ground.controlServer.renewJoinLink(robin, server));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> helpers.set(robin, robin.id(), Set.of(server, other)));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> helpers.list(robin));
        assertThat(ground.activities.whats()).containsSubsequence(What.HELPER_ADDED, What.STARTED, What.COMMAND_TYPED,
                What.PLAYER_ADDED, What.STOPPED);
        assertThat(ground.activities.last(What.COMMAND_TYPED).by()).contains("robin");
        assertThat(ground.activities.last(What.HELPER_ADDED).target()).contains(robin.id().value());
    }

    /** Otherwise it would take until they load the page again. */
    @Test
    void whoeverHasChunkyardOpenNoticesAtOnce() {
        ServerId server = ground.onlineServer("26.4.1");
        ground.onlineServer("26.4.1");
        News news = new News();
        Runnable stop = view.watch(robin(), Optional.empty(), news);
        assertThat(news.heard).isEmpty();

        helpers.set(ground.alex, ground.robin.id(), Set.of(server));
        assertThat(news.heard).containsExactly("ONLINE");

        News console = new News();
        view.watch(robin(), Optional.of(server), console);
        ground.print(server, "Mika joined the game");
        await(() -> console.heard.contains("Mika joined the game"));

        helpers.set(ground.alex, ground.robin.id(), Set.of());
        assertThat(news.heard).last().isEqualTo("gone");
        int before = console.heard.size();
        ground.print(server, "Mika left the game");
        await(() -> ground.fleet.now(server).status().players().isEmpty());
        assertThat(console.heard).hasSize(before);
        stop.run();
    }

    @Test
    void nobodyHelpsWithoutHavingSignedIn() {
        ServerId server = ground.stoppedServer("26.4.1");

        assertRefused(ErrorCode.PERSON_NOT_FOUND, () -> helpers.set(ground.alex, ground.alex.id(), Set.of(server)));
        assertRefused(ErrorCode.SERVER_NOT_FOUND, () -> helpers.set(ground.alex, ground.robin.id(),
                Set.of(new ServerId(UUID.randomUUID()))));
    }

    /** As the sign-in makes it with every request. */
    private Actor robin() {
        return new Actor(ground.robin.id(), "robin", false, ground.access.of(ground.robin.id()));
    }

    private final class OnlyRobin implements Accounts {

        @Override
        public Optional<Account> find(String issuer, String subject) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Account> all() {
            return List.of(new Account(ground.robin.id(), "https://auth.example.com", "1", "robin", false, Playground.START));
        }

        @Override
        public Account remember(String issuer, String subject, String name, boolean admin, Instant seenAt) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class News implements ServerWatcher {

        private final List<String> heard = new CopyOnWriteArrayList<>();

        @Override
        public void changed(ServerNow now) {
            heard.add(now.status().state().name());
        }

        @Override
        public void gone(ServerId server) {
            heard.add("gone");
        }

        @Override
        public void console(List<LogLine> lines) {
            lines.forEach(this::line);
        }

        @Override
        public void line(LogLine line) {
            heard.add(line.text());
        }
    }
}
