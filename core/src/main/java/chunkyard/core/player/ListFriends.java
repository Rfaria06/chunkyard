package chunkyard.core.player;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import chunkyard.core.ChunkyardException;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerNow;

/** Everybody who plays on any of the servers. */
@UseCase
public final class ListFriends {

    private static final Logger LOG = System.getLogger(ListFriends.class.getName());

    private final ServerFleet fleet;
    private final PlayerBook book;

    public ListFriends(ServerFleet fleet, PlayerBook book) {
        this.fleet = fleet;
        this.book = book;
    }

    /** By name. Helpers only see who can join the servers that they help on. */
    public List<Friend> all(Actor actor) {
        Map<PlayerId, Draft> drafts = new LinkedHashMap<>();
        for (ServerNow now : fleet.all()) {
            Server server = now.server();
            if (actor.mayHelpOn(server.id())) {
                peopleOn(server).forEach(player ->
                        drafts.computeIfAbsent(player.profile().id(), _ -> new Draft()).add(server.id(), player));
            }
        }
        return drafts.values().stream().map(Draft::finish)
                .sorted(Comparator.comparing(friend -> friend.profile().name(), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private List<Player> peopleOn(Server server) {
        try {
            PlayerList list = book.list(server.id());
            return list.players().stream()
                    .filter(player -> player.ban().isEmpty())
                    .filter(player -> list.open() || player.allowed() || player.playing() || player.role() != Role.PLAYER)
                    .toList();
        } catch (ChunkyardException e) {
            // The others are still worth showing.
            LOG.log(Level.WARNING, "Could not read who can join " + server.name(), e);
            return List.of();
        }
    }

    /** Collects what the different servers say about one person. */
    private static final class Draft {

        private Profile profile;
        private final List<ServerId> servers = new ArrayList<>();
        private Optional<ServerId> playing = Optional.empty();
        private Optional<Instant> lastSeen = Optional.empty();

        private void add(ServerId server, Player player) {
            profile = player.profile();
            servers.add(server);
            if (player.playing()) {
                playing = Optional.of(server);
            }
            lastSeen = player.lastSeen().filter(seen -> lastSeen.isEmpty() || seen.isAfter(lastSeen.get())).or(() -> lastSeen);
        }

        private Friend finish() {
            return new Friend(profile, List.copyOf(servers), playing, lastSeen);
        }
    }
}
