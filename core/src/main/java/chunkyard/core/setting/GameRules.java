package chunkyard.core.setting;

import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import chunkyard.core.ChunkyardException;
import chunkyard.core.server.MinecraftVersion;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerEvents;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerState;
import chunkyard.core.setting.Place.Rule;
import chunkyard.core.world.WorldShelf;

/**
 * The settings that are part of a world. Only a server that is online can say or change them, so the last answers are
 * kept with the world, together with what somebody changed since.
 */
public final class GameRules implements ServerEvents {

    private static final Logger LOG = System.getLogger(GameRules.class.getName());
    /** Asked and told, and in the words of every version since 1.12. */
    private static final Pattern ANSWER = Pattern.compile("(?:Game ?rule )?\\w+ "
            + "(?:=|is currently set to:?|is now set to:?|has been updated to|is already set to:?) (\\w+)");

    /** A server can do without the Nether or the End. */
    private static final Pattern DONE = Pattern.compile(ANSWER.pattern() + "|Unknown dimension .*");
    private static final List<String> OTHER_DIMENSIONS = List.of("execute in minecraft:the_nether run ",
            "execute in minecraft:the_end run ");

    private final ServerFleet fleet;
    private final WorldShelf shelf;
    /** Whoever asks or tells a server also writes it down before the next one does, or an older answer could be the last. */
    private final Map<ServerId, Object> talking = new ConcurrentHashMap<>();

    public GameRules(ServerFleet fleet, WorldShelf shelf) {
        this.fleet = fleet;
        this.shelf = shelf;
    }

    /** Somebody can also have changed them in the game, so a server that is online is asked. */
    Map<Setting, String> all(Server server) {
        Map<Setting, Rule> rules = rulesOf(server);
        String world = shelf.inUse(server.id());
        if (fleet.now(server.id()).status().state() == ServerState.ONLINE) {
            try {
                ask(server.id(), world, rules);
            } catch (ChunkyardException e) {
                // The last answers are still better than none.
                LOG.log(Level.DEBUG, "The server " + server.name() + " did not say its game rules", e);
            }
        }
        Map<Setting, String> all = new EnumMap<>(Setting.class);
        rules.forEach((setting, rule) -> all.put(setting,
                shelf.note(server.id(), world, WorldShelf.WAITING_RULE + setting)
                        .or(() -> shelf.note(server.id(), world, WorldShelf.RULE + setting))
                        .orElseGet(() -> setting.normal(new MinecraftVersion(server.version())))));
        return all;
    }

    void change(Server server, Setting setting, Rule rule, String value) {
        String world = shelf.inUse(server.id());
        if (fleet.awaitOnline(server.id())) {
            tell(server, world, Map.of(setting, rule), Map.of(setting, value));
        } else {
            shelf.note(server.id(), world, Map.of(WorldShelf.WAITING_RULE + setting, value), Set.of());
        }
    }

    @Override
    public void online(Server server) {
        Map<Setting, Rule> rules = rulesOf(server);
        String world = shelf.inUse(server.id());
        Map<Setting, String> waiting = new EnumMap<>(Setting.class);
        rules.keySet().forEach(setting -> shelf.note(server.id(), world, WorldShelf.WAITING_RULE + setting)
                .filter(setting::accepts)
                .ifPresent(value -> waiting.put(setting, value)));
        tell(server, world, rules, waiting);
        ask(server.id(), world, rules);
    }

    private Object talking(ServerId server) {
        return talking.computeIfAbsent(server, _ -> new Object());
    }

    private void tell(Server server, String world, Map<Setting, Rule> rules, Map<Setting, String> values) {
        if (values.isEmpty()) {
            return;
        }
        synchronized (talking(server.id())) {
            tellNow(server, world, rules, values);
        }
    }

    private void tellNow(Server server, String world, Map<Setting, Rule> rules, Map<Setting, String> values) {
        List<String> commands = values.entrySet().stream()
                .map(change -> "gamerule " + rules.get(change.getKey()).name() + " "
                        + rules.get(change.getKey()).toMinecraft(change.getValue()))
                .toList();
        fleet.ask(server.id(), commands, ANSWER);
        // Before 1.13, nobody could do that from the console.
        if (server.kind().hasRulesInEveryDimension() && new MinecraftVersion(server.version()).isAtLeast("1.13")) {
            fleet.ask(server.id(), OTHER_DIMENSIONS.stream()
                    .flatMap(dimension -> commands.stream().map(command -> dimension + command))
                    .toList(), DONE);
        }
        Map<String, String> known = new HashMap<>();
        Set<String> done = new HashSet<>();
        values.forEach((setting, value) -> {
            known.put(WorldShelf.RULE + setting, value);
            done.add(WorldShelf.WAITING_RULE + setting);
        });
        shelf.note(server.id(), world, known, done);
    }

    private void ask(ServerId server, String world, Map<Setting, Rule> rules) {
        synchronized (talking(server)) {
            askNow(server, world, rules);
        }
    }

    /** The answers come in the same order as the questions. */
    private void askNow(ServerId server, String world, Map<Setting, Rule> rules) {
        List<Setting> asked = List.copyOf(rules.keySet());
        List<String> answers = fleet.ask(server,
                asked.stream().map(setting -> "gamerule " + rules.get(setting).name()).toList(), ANSWER);
        Map<String, String> known = new HashMap<>();
        for (int i = 0; i < asked.size(); i++) {
            Matcher answer = ANSWER.matcher(answers.get(i));
            if (answer.matches()) {
                Setting setting = asked.get(i);
                known.put(WorldShelf.RULE + setting, setting.fromMinecraft(rules.get(setting), answer.group(1)));
            }
        }
        shelf.note(server, world, known, Set.of());
    }

    private static Map<Setting, Rule> rulesOf(Server server) {
        Map<Setting, Rule> rules = new EnumMap<>(Setting.class);
        for (Setting setting : Setting.values()) {
            if (setting.in(new MinecraftVersion(server.version())) instanceof Rule rule) {
                rules.put(setting, rule);
            }
        }
        return rules;
    }
}
