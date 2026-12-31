package chunkyard.core.player;

import static chunkyard.core.Playground.MIKA;
import static chunkyard.core.Playground.SOFIE;
import static chunkyard.core.Playground.START;
import static chunkyard.core.Playground.assertRefused;
import static chunkyard.core.Playground.await;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.account.Actor;
import chunkyard.core.player.port.PlayerFiles.Operator;
import chunkyard.core.server.ServerId;

class PlayersTest {

    private static final String NEW = "26.4.1";
    private static final String OLD = "1.17.1";

    private final Playground ground = new Playground();
    private final PlayerBook book = new PlayerBook(ground.fleet, ground.properties, ground.files, ground.notes,
            ground.control, () -> ground.runtime.now);
    private final ManagePlayers players = new ManagePlayers(ground.fleet, book, new Playground.Everybody(), ground.diary,
            () -> ground.runtime.now);

    PlayersTest() {
        ground.fleet.listen(book);
    }

    @AfterEach
    void close() {
        ground.close();
    }

    @Test
    void aFriendIsAddedByNameWhetherOrNotTheServerRuns() {
        ServerId server = ground.stoppedServer(NEW);

        assertThat(players.add(ground.alex, server, " mika ").players())
                .containsExactly(new Player(MIKA, Role.PLAYER, true, false, Optional.empty(), Optional.empty()));
        assertRefused(ErrorCode.PLAYER_UNKNOWN, () -> players.add(ground.alex, server, "nobody"));
        assertRefused(ErrorCode.PLAYER_UNKNOWN, () -> players.add(ground.alex, server, "mika\nstop"));

        ground.start(server);
        assertThat(ground.typed(server)).doesNotContain("whitelist reload");
        ground.forgotten.set(1);
        players.add(ground.alex, server, "sofie");
        assertThat(ground.typed(server)).endsWith("whitelist reload", "whitelist list", "whitelist reload", "whitelist list");
        assertThat(players.add(ground.alex, server, "sofie").players())
                .extracting(player -> player.profile().name()).containsExactly("Mika", "sofie");
    }

    @Test
    void whoeverIsRemovedHasToLeaveAndIsNoOperatorAnymore() {
        ServerId server = ground.onlineServer(NEW);
        players.add(ground.alex, server, "Mika");
        ground.print(server, "Mika joined the game");
        await(() -> list(server, MIKA).filter(Player::playing).isPresent());
        players.setRole(ground.alex, server, MIKA.id(), Role.OPERATOR);

        players.remove(ground.alex, server, MIKA.id());

        assertThat(ground.typed(server)).contains("whitelist reload", "kick Mika");
        await(() -> list(server, MIKA).filter(player -> !player.playing()).isPresent());
        assertThat(list(server, MIKA)).contains(
                new Player(MIKA, Role.PLAYER, false, false, Optional.of(START), Optional.empty()));
    }

    @Test
    void rolesReachANewServerThroughItsControl() {
        ServerId server = ground.onlineServer(NEW);
        players.add(ground.alex, server, "Mika");

        players.setRole(ground.alex, server, MIKA.id(), Role.MODERATOR);
        assertThat(ground.files.operators(server)).containsExactly(new Operator(MIKA, 3));
        players.setRole(ground.alex, server, MIKA.id(), Role.OPERATOR);
        assertThat(ground.files.operators(server)).containsExactly(new Operator(MIKA, 4));
        players.setRole(ground.alex, server, MIKA.id(), Role.PLAYER);
        assertThat(ground.files.operators(server)).isEmpty();
        assertThat(ground.typed(server)).noneMatch(line -> line.contains("op "));
    }

    @Test
    void anOldServerLearnsAboutModeratorsWhenItStarts() {
        ServerId server = ground.onlineServer(OLD);
        players.add(ground.alex, server, "Mika");

        assertRefused(ErrorCode.ROLE_NEEDS_STOP,
                () -> players.setRole(ground.alex, server, MIKA.id(), Role.MODERATOR));
        players.setRole(ground.alex, server, MIKA.id(), Role.OPERATOR);
        assertThat(ground.typed(server)).endsWith("op Mika");

        ground.stop(server);
        players.setRole(ground.alex, server, MIKA.id(), Role.MODERATOR);
        assertThat(list(server, MIKA).orElseThrow().role()).isEqualTo(Role.MODERATOR);
    }

    @Test
    void aBanEndsOnItsOwn() {
        ServerId server = ground.onlineServer(NEW);
        players.add(ground.alex, server, "Mika");
        var tomorrow = START.plus(Duration.ofDays(1));

        players.ban(ground.alex, server, MIKA.id(), "took my iron", Optional.of(tomorrow));

        assertThat(ground.typed(server)).endsWith("ban Mika took my iron");
        assertThat(list(server, MIKA).orElseThrow().ban())
                .contains(new Ban("took my iron", START, Optional.of(tomorrow)));
        book.endBans();
        assertThat(list(server, MIKA).orElseThrow().ban()).isPresent();

        ground.runtime.now = tomorrow;
        book.endBans();
        assertThat(ground.typed(server)).endsWith("pardon Mika");
        assertThat(list(server, MIKA)).contains(
                new Player(MIKA, Role.PLAYER, true, false, Optional.empty(), Optional.empty()));
        assertThat(ground.notes.endingBefore(tomorrow)).isEmpty();
    }

    @Test
    void peopleAreBannedAndForgivenWhileTheServerIsOff() {
        ServerId server = ground.stoppedServer(NEW);
        players.add(ground.alex, server, "Mika");

        players.ban(ground.alex, server, MIKA.id(), "", Optional.empty());
        assertThat(list(server, MIKA).orElseThrow().ban()).contains(new Ban("", START, Optional.empty()));
        players.pardon(ground.alex, server, MIKA.id());
        assertThat(list(server, MIKA).orElseThrow().ban()).isEmpty();

        assertRefused(ErrorCode.BAN_INVALID,
                () -> players.ban(ground.alex, server, MIKA.id(), "", Optional.of(START)));
        assertRefused(ErrorCode.BAN_INVALID,
                () -> players.ban(ground.alex, server, MIKA.id(), "a\nstop", Optional.empty()));
        assertRefused(ErrorCode.PLAYER_NOT_FOUND, () -> players.pardon(ground.alex, server, SOFIE.id()));
    }

    @Test
    void whoeverWasHereIsRememberedWithTheTimeFromTheLog() {
        ServerId server = ground.onlineServer(NEW);
        ground.files.recent.put(server, List.of(MIKA, SOFIE));
        ground.properties.isFollowed(server, "white-list", "false");

        ground.print(server, "Mika joined the game");
        await(() -> list(server, MIKA).isPresent());
        assertThat(players.list(ground.alex, server).open()).isTrue();
        ground.runtime.now = START.plusSeconds(60);
        ground.print(server, "Mika left the game");

        await(() -> list(server, MIKA).filter(Player::playing).isEmpty());
        await(() -> list(server, MIKA).flatMap(Player::lastSeen).equals(Optional.of(START.plusSeconds(60))));
        assertThat(list(server, SOFIE)).isEmpty();
    }

    @Test
    void aServerThatDoesNotListenIsNoticed() {
        ServerId server = ground.onlineServer(OLD);
        players.add(ground.alex, server, "Mika");
        ground.runtime.answers = (id, line) -> Optional.empty();

        assertRefused(ErrorCode.SERVER_NOT_ANSWERING, () -> players.add(ground.alex, server, "sofie"));
        assertRefused(ErrorCode.SERVER_NOT_ANSWERING,
                () -> players.setRole(ground.alex, server, MIKA.id(), Role.OPERATOR));
    }

    @Test
    void onlyAdminsAndHelpersChangeWhoCanJoin() {
        ServerId server = ground.stoppedServer(NEW);
        Map<String, Runnable> requests = Map.of(
                "list", () -> players.list(ground.robin, server),
                "add", () -> players.add(ground.robin, server, "Mika"),
                "remove", () -> players.remove(ground.robin, server, MIKA.id()),
                "role", () -> players.setRole(ground.robin, server, MIKA.id(), Role.OPERATOR),
                "kick", () -> players.kick(ground.robin, server, MIKA.id(), ""),
                "ban", () -> players.ban(ground.robin, server, MIKA.id(), "", Optional.empty()),
                "pardon", () -> players.pardon(ground.robin, server, MIKA.id()));

        requests.forEach((name, request) -> assertRefused(ErrorCode.SERVER_NOT_FOUND, request::run));
        assertRefused(ErrorCode.ADMIN_ONLY, () -> players.find(ground.robin, "Mika"));
        assertThat(players.skin(ground.robin, "Mika")).isNotEmpty();
    }

    @Test
    void everybodyIsInOneListWhereverTheyPlay() {
        ServerId one = ground.onlineServer(NEW);
        ServerId two = ground.stoppedServer(NEW);
        ListFriends friends = new ListFriends(ground.fleet, book);
        assertThat(friends.all(ground.alex)).isEmpty();
        players.add(ground.alex, one, "sofie");
        players.add(ground.alex, one, "mika");
        players.add(ground.alex, two, "mika");
        ground.print(one, "Mika joined the game");
        await(() -> !ground.notes.of(one).isEmpty());

        assertThat(friends.all(ground.alex)).containsExactly(
                new Friend(MIKA, List.of(one, two), Optional.of(one), Optional.of(Playground.START)),
                new Friend(SOFIE, List.of(one), Optional.empty(), Optional.empty()));
        assertThat(friends.all(new Actor(ground.robin.id(), "robin", false, Set.of(two)))).singleElement()
                .isEqualTo(new Friend(MIKA, List.of(two), Optional.empty(), Optional.empty()));
        assertThat(friends.all(ground.robin)).isEmpty();
    }

    private Optional<Player> list(ServerId server, Profile who) {
        return players.list(ground.alex, server).players().stream()
                .filter(player -> player.profile().equals(who))
                .findFirst();
    }
}
