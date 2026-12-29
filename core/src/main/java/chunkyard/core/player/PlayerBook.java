package chunkyard.core.player;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.player.port.PlayerFiles;
import chunkyard.core.player.port.PlayerFiles.Banned;
import chunkyard.core.player.port.PlayerFiles.Operator;
import chunkyard.core.player.port.PlayerNotes;
import chunkyard.core.player.port.PlayerNotes.BanEnd;
import chunkyard.core.player.port.PlayerNotes.Note;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerEvents;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.server.ServerState;
import chunkyard.core.server.port.ServerControl;

/**
 * Who may join each server and what they may do there. It checks no permissions, so it is only for the use cases.
 *
 * <p>While a server is off, its files are changed and it reads them with the next start. A running server has the lists
 * in its memory and has to be told, and what its files say afterwards shows whether it listened.
 */
public final class PlayerBook implements ServerEvents {

    private static final Logger LOG = System.getLogger(PlayerBook.class.getName());
    /** Everything else could mean something else in a console. Minecraft has no other names. */
    private static final Pattern NAME = Pattern.compile("\\w{1,16}");

    private static final Pattern ALLOWED = Pattern.compile("There are (no|\\d+) .*whitelisted player.*");
    private static final int TRIES_TO_RELOAD = 5;

    private final ServerFleet fleet;
    private final ServerProperties properties;
    private final PlayerFiles files;
    private final PlayerNotes notes;
    private final ServerControl control;
    private final InstantSource clock;

    public PlayerBook(ServerFleet fleet, ServerProperties properties, PlayerFiles files, PlayerNotes notes,
            ServerControl control, InstantSource clock) {
        this.fleet = fleet;
        this.properties = properties;
        this.files = files;
        this.notes = notes;
        this.control = control;
        this.clock = clock;
    }

    PlayerList list(ServerId server) {
        List<String> playing = fleet.now(server).status().players();
        Map<PlayerId, Draft> drafts = new LinkedHashMap<>();
        for (Note note : notes.of(server)) {
            Draft draft = draft(drafts, note.profile());
            draft.lastSeen = note.lastSeen();
            draft.bannedUntil = note.bannedUntil();
        }
        files.allowed(server).forEach(profile -> draft(drafts, profile).allowed = true);
        files.operators(server).forEach(operator -> draft(drafts, operator.profile()).role = Role.of(operator.level()));
        files.banned(server).forEach(banned -> draft(drafts, banned.profile()).banned = Optional.of(banned));
        for (Profile profile : files.recent(server)) {
            if (playing.contains(profile.name())) {
                draft(drafts, profile);
            }
        }
        return new PlayerList(properties.isOpen(server), drafts.values().stream()
                .map(draft -> draft.finish(playing.contains(draft.profile.name())))
                // Somebody whose ban is over and who never joined has nothing to do with the server anymore.
                .filter(player -> player.allowed() || player.playing() || player.role() != Role.PLAYER
                        || player.lastSeen().isPresent() || player.ban().isPresent())
                .sorted(Comparator.comparing(player -> player.profile().name(), String.CASE_INSENSITIVE_ORDER))
                .toList());
    }

    private static Draft draft(Map<PlayerId, Draft> drafts, Profile profile) {
        Draft draft = drafts.computeIfAbsent(profile.id(), id -> new Draft());
        draft.profile = profile;
        return draft;
    }

    /** Somebody who is playing right now can be unknown for a moment, until the server has written down who they are. */
    private Player get(ServerId server, PlayerId id) {
        return list(server).players().stream()
                .filter(player -> player.profile().id().equals(id))
                .findFirst()
                .orElseThrow(() -> new ChunkyardException(ErrorCode.PLAYER_NOT_FOUND));
    }

    synchronized void allow(ServerId server, Profile who) {
        List<Profile> allowed = new ArrayList<>(files.allowed(server));
        allowed.removeIf(profile -> profile.id().equals(who.id()));
        allowed.add(who);
        setAllowed(server, allowed);
    }

    /** Whoever is playing has to leave. */
    void remove(ServerId server, PlayerId id) {
        Player player = get(server, id);
        // An operator can join without being on the list.
        setRole(server, player, Role.PLAYER);
        synchronized (this) {
            setAllowed(server, files.allowed(server).stream().filter(profile -> !profile.id().equals(id)).toList());
        }
        if (player.playing() && !properties.isOpen(server)
                && !fleet.await(() -> !isPlaying(server, player.profile()))) {
            // Older versions only look at the list when somebody joins.
            fleet.tell(server, "kick " + typeable(player.profile()));
        }
    }

    /**
     * The only list that a running server reads again when it is told to. No file shows whether it could, so it is asked
     * how many it knows. A file that was just replaced can be missing for a moment, depending on the disk.
     */
    private void setAllowed(ServerId server, List<Profile> allowed) {
        files.setAllowed(server, allowed);
        ServerState state = fleet.now(server).status().state();
        if (state == ServerState.STARTING) {
            // It has read the file or is about to, and does this as soon as it can.
            fleet.tell(server, "whitelist reload");
        } else if (state == ServerState.ONLINE) {
            List<String> count = allowed.isEmpty() ? List.of("no", "0") : List.of(String.valueOf(allowed.size()));
            for (int tries = 0; tries < TRIES_TO_RELOAD; tries++) {
                fleet.tell(server, "whitelist reload");
                Matcher answer = ALLOWED.matcher(fleet.ask(server, List.of("whitelist list"), ALLOWED).getFirst());
                if (answer.matches() && count.contains(answer.group(1))) {
                    return;
                }
            }
            throw new ChunkyardException(ErrorCode.SERVER_NOT_ANSWERING);
        }
    }

    void setRole(ServerId server, PlayerId id, Role role) {
        setRole(server, get(server, id), role);
    }

    private void setRole(ServerId server, Player player, Role role) {
        if (player.role() == role) {
            return;
        }
        Profile who = player.profile();
        if (!fleet.awaitOnline(server)) {
            synchronized (this) {
                List<Operator> operators = new ArrayList<>(files.operators(server));
                operators.removeIf(operator -> operator.profile().id().equals(who.id()));
                if (role != Role.PLAYER) {
                    operators.add(new Operator(who, role.level()));
                }
                files.setOperators(server, operators);
            }
            return;
        }
        Optional<ServerControl.Access> access = properties.control(fleet.now(server).server());
        if (access.isPresent()) {
            if (role == Role.PLAYER) {
                control.removeOperator(access.get(), who.id().value(), who.name());
            } else {
                control.makeOperator(access.get(), who.id().value(), who.name(), role.level());
            }
        } else {
            tellRole(server, player, role);
        }
        require(() -> roleOf(server, who) == role);
    }

    private void tellRole(ServerId server, Player player, Role role) {
        if (role == Role.MODERATOR) {
            throw new ChunkyardException(ErrorCode.ROLE_NEEDS_STOP);
        }
        String name = typeable(player.profile());
        if (player.role() != Role.PLAYER) {
            fleet.tell(server, "deop " + name);
        }
        if (role == Role.OPERATOR) {
            fleet.tell(server, "op " + name);
        }
    }

    private Role roleOf(ServerId server, Profile who) {
        return files.operators(server).stream()
                .filter(operator -> operator.profile().id().equals(who.id()))
                .map(operator -> Role.of(operator.level()))
                .findFirst()
                .orElse(Role.PLAYER);
    }

    void kick(ServerId server, PlayerId id, String reason) {
        Profile who = get(server, id).profile();
        if (isPlaying(server, who)) {
            fleet.tell(server, withReason("kick " + typeable(who), reason));
            require(() -> !isPlaying(server, who));
        }
    }

    private boolean isPlaying(ServerId server, Profile who) {
        return fleet.now(server).status().players().contains(who.name());
    }

    /** They stay on the list of people who can join, so they can as soon as the ban is over. */
    void ban(ServerId server, PlayerId id, String reason, Optional<Instant> until) {
        Profile who = get(server, id).profile();
        if (!isBanned(server, who)) {
            if (fleet.awaitOnline(server)) {
                fleet.tell(server, withReason("ban " + typeable(who), reason));
                require(() -> isBanned(server, who));
            } else {
                synchronized (this) {
                    List<Banned> banned = new ArrayList<>(files.banned(server));
                    banned.add(new Banned(who, reason, clock.instant()));
                    files.setBanned(server, banned);
                }
            }
        }
        notes.bannedUntil(server, who, until);
    }

    void pardon(ServerId server, PlayerId id) {
        pardon(server, get(server, id).profile());
    }

    private void pardon(ServerId server, Profile who) {
        if (isBanned(server, who)) {
            if (fleet.awaitOnline(server)) {
                fleet.tell(server, "pardon " + typeable(who));
                require(() -> !isBanned(server, who));
            } else {
                synchronized (this) {
                    files.setBanned(server, files.banned(server).stream()
                            .filter(banned -> !banned.profile().id().equals(who.id())).toList());
                }
            }
        }
        notes.bannedUntil(server, who, Optional.empty());
    }

    private boolean isBanned(ServerId server, Profile who) {
        return files.banned(server).stream().anyMatch(banned -> banned.profile().id().equals(who.id()));
    }

    /** Ends every ban whose time is over, again and again, until the thread is interrupted. */
    public void run(Duration pause) throws InterruptedException {
        while (true) {
            endBans();
            Thread.sleep(pause);
        }
    }

    void endBans() {
        try {
            for (BanEnd end : notes.endingBefore(clock.instant())) {
                try {
                    pardon(end.server(), end.player());
                } catch (ChunkyardException e) {
                    LOG.log(Level.WARNING, "A ban is over but could not be ended yet", e);
                }
            }
        } catch (RuntimeException e) {
            LOG.log(Level.ERROR, "Could not find out which bans are over", e);
        }
    }

    @Override
    public void seen(Server server, Collection<String> names, Instant at) {
        Map<String, Profile> known = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Stream.concat(files.allowed(server.id()).stream(), files.recent(server.id()).stream())
                .forEach(profile -> known.put(profile.name(), profile));
        Set.copyOf(names).stream()
                .filter(known::containsKey)
                .forEach(name -> notes.seen(server.id(), known.get(name), at));
    }

    private void require(BooleanSupplier happened) {
        BooleanSupplier written = () -> {
            try {
                return happened.getAsBoolean();
            } catch (ChunkyardException e) {
                // The server is just writing the file.
                return false;
            }
        };
        if (!fleet.await(written)) {
            throw new ChunkyardException(ErrorCode.SERVER_NOT_ANSWERING);
        }
    }

    private static String withReason(String command, String reason) {
        return reason.isEmpty() ? command : command + " " + reason;
    }

    private static String typeable(Profile who) {
        if (!NAME.matcher(who.name()).matches()) {
            throw new ChunkyardException(ErrorCode.PLAYER_UNKNOWN);
        }
        return who.name();
    }

    /** Collects what the different files and notes say about one person. */
    private static final class Draft {

        private Profile profile;
        private Role role = Role.PLAYER;
        private boolean allowed;
        private Optional<Instant> lastSeen = Optional.empty();
        private Optional<Banned> banned = Optional.empty();
        private Optional<Instant> bannedUntil = Optional.empty();

        private Player finish(boolean playing) {
            return new Player(profile, role, allowed, playing, lastSeen,
                    banned.map(ban -> new Ban(ban.reason(), ban.since(), bannedUntil)));
        }
    }
}
