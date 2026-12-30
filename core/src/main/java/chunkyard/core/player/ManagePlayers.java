package chunkyard.core.player;

import java.time.Instant;
import java.time.InstantSource;
import java.util.Optional;
import java.util.regex.Pattern;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.player.port.Profiles;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;

/** Every change answers with the list as it is afterwards. */
@UseCase
public final class ManagePlayers {

    private static final Pattern NAME = Pattern.compile("\\w{1,16}");
    private static final Pattern REASON = Pattern.compile("[^\\p{Cntrl}]{0,100}");

    private final ServerFleet fleet;
    private final PlayerBook book;
    private final Profiles profiles;
    private final Diary diary;
    private final InstantSource clock;

    public ManagePlayers(ServerFleet fleet, PlayerBook book, Profiles profiles, Diary diary, InstantSource clock) {
        this.fleet = fleet;
        this.book = book;
        this.profiles = profiles;
        this.diary = diary;
        this.clock = clock;
    }

    public PlayerList list(Actor actor, ServerId server) {
        actor.requireHelper(server);
        return book.list(server);
    }

    /** Looks somebody up by their Minecraft name, for example while a person still types it. */
    public Profile find(Actor actor, String name) {
        actor.requireHelper();
        String wanted = name.strip();
        if (!NAME.matcher(wanted).matches()) {
            throw new ChunkyardException(ErrorCode.PLAYER_UNKNOWN);
        }
        return profiles.find(wanted).orElseThrow(() -> new ChunkyardException(ErrorCode.PLAYER_UNKNOWN));
    }

    /** The picture somebody wears in the game. It is public, so everyone who is signed in may see it. */
    public byte[] skin(Actor actor, String name) {
        return Optional.of(name)
                .filter(wanted -> NAME.matcher(wanted).matches())
                .flatMap(profiles::skin)
                .orElseThrow(() -> new ChunkyardException(ErrorCode.PLAYER_UNKNOWN));
    }

    public PlayerList add(Actor actor, ServerId server, String name) {
        actor.requireHelper(server);
        Profile who = find(actor, name);
        book.allow(server, who);
        note(actor, server, What.PLAYER_ADDED, who);
        return book.list(server);
    }

    /** They cannot join anymore, and if they are playing they have to leave. */
    public PlayerList remove(Actor actor, ServerId server, PlayerId player) {
        actor.requireHelper(server);
        Profile who = book.get(server, player).profile();
        book.remove(server, player);
        note(actor, server, What.PLAYER_REMOVED, who);
        return book.list(server);
    }

    public PlayerList setRole(Actor actor, ServerId server, PlayerId player, Role role) {
        actor.requireHelper(server);
        Player before = book.get(server, player);
        book.setRole(server, player, role);
        if (before.role() != role) {
            diary.note(actor, fleet.now(server).server(), What.ROLE_CHANGED, before.profile().name(), before.role().name(),
                    role.name());
        }
        return book.list(server);
    }

    /** They can join again right away. */
    public PlayerList kick(Actor actor, ServerId server, PlayerId player, String reason) {
        actor.requireHelper(server);
        Profile who = book.get(server, player).profile();
        book.kick(server, player, valid(reason));
        note(actor, server, What.KICKED, who);
        return book.list(server);
    }

    /** @param until empty for a ban that only ends when somebody ends it */
    public PlayerList ban(Actor actor, ServerId server, PlayerId player, String reason, Optional<Instant> until) {
        actor.requireHelper(server);
        if (until.isPresent() && !until.get().isAfter(clock.instant())) {
            throw new ChunkyardException(ErrorCode.BAN_INVALID);
        }
        Profile who = book.get(server, player).profile();
        book.ban(server, player, valid(reason), until);
        note(actor, server, What.BANNED, who);
        return book.list(server);
    }

    public PlayerList pardon(Actor actor, ServerId server, PlayerId player) {
        actor.requireHelper(server);
        Profile who = book.get(server, player).profile();
        book.pardon(server, player);
        note(actor, server, What.BAN_ENDED, who);
        return book.list(server);
    }

    private void note(Actor actor, ServerId server, What what, Profile who) {
        diary.note(actor, fleet.now(server).server(), what, who.name());
    }

    private static String valid(String reason) {
        String stripped = reason.strip();
        if (!REASON.matcher(stripped).matches()) {
            throw new ChunkyardException(ErrorCode.BAN_INVALID);
        }
        return stripped;
    }
}
