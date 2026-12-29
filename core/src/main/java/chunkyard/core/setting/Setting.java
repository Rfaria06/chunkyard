package chunkyard.core.setting;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;

import chunkyard.core.server.MinecraftVersion;
import chunkyard.core.setting.Place.Command;
import chunkyard.core.setting.Place.Nowhere;
import chunkyard.core.setting.Place.Own;
import chunkyard.core.setting.Place.Property;
import chunkyard.core.setting.Place.Rule;

/**
 * Everything people can change about how a server plays, in the order they see it. The names never change, because
 * scripts and the history of changes use them.
 */
public enum Setting {

    DIFFICULTY(Group.GAME, choice("easy", "peaceful", "easy", "normal", "hard"), version -> new Property("difficulty",
            Optional.of("difficulty"), Optional.of(new Command("difficulty", Map.of(), false)),
            version.isAtLeast("1.14") ? Map.of() : Map.of("peaceful", "0", "easy", "1", "normal", "2", "hard", "3"))),
    KEEP_INVENTORY(Group.GAME, toggle(false), rule("keepInventory", "keep_inventory")),
    PVP(Group.GAME, toggle(true), untilRule(property("pvp"), "pvp", "pvp")),
    /** The share of people who have to sleep, in percent. */
    SLEEPING(Group.GAME, choice("100", "1", "50", "100"),
            since("1.17", rule("playersSleepingPercentage", "players_sleeping_percentage"))),
    MONSTERS(Group.GAME, toggle(true), untilRule(property("spawn-monsters"), "spawnMonsters", "spawn_monsters")),
    GRIEFING(Group.GAME, toggle(true), rule("mobGriefing", "mob_griefing")),
    /** Since 1.21.11 it is a distance around players. */
    FIRE(Group.GAME, toggle(true), version -> version.isAtLeast("1.21.11")
            ? new Rule("fire_spread_radius_around_player", Map.of("true", "128", "false", "0"))
            : new Rule("doFireTick", Map.of())),
    PHANTOMS(Group.GAME, toggle(true), since("1.15", rule("doInsomnia", "spawn_phantoms"))),
    DAYLIGHT(Group.GAME, toggle(true), rule("doDaylightCycle", "advance_time")),
    WEATHER(Group.GAME, toggle(true), rule("doWeatherCycle", "advance_weather")),
    /** What somebody starts with who joins for the first time. */
    GAME_MODE(Group.GAME, choice("survival", "survival", "creative", "adventure"), version -> new Property("gamemode",
            Optional.of("game_mode"), Optional.of(new Command("defaultgamemode", Map.of(), false)),
            version.isAtLeast("1.14") ? Map.of() : Map.of("survival", "0", "creative", "1", "adventure", "2"))),
    FLYING(Group.GAME, toggle(false), property("allow-flight", "allow_flight")),
    COMMAND_BLOCKS(Group.GAME, toggle(true),
            untilRule(property("enable-command-block"), "commandBlocksEnabled", "command_blocks_work")),

    ALLOWLIST(Group.PEOPLE, toggle(true), version -> new Property("white-list", Optional.of("use_allowlist"),
            Optional.of(new Command("whitelist", Map.of("true", "on", "false", "off"), true)), Map.of())),
    MAX_PLAYERS(Group.PEOPLE, number(20, 1, 200), property("max-players", "max_players")),
    /** In minutes, or 0 for never. */
    IDLE_KICK(Group.PEOPLE, choice("0", "0", "15", "30", "60"), version -> new Property("player-idle-timeout",
            Optional.of("player_idle_timeout"), Optional.of(new Command("setidletimeout", Map.of(), true)), Map.of())),
    /** Whether only operators can build where the world starts. */
    SPAWN_PROTECTION(Group.PEOPLE, toggle(true), version -> new Property("spawn-protection",
            Optional.of("spawn_protection_radius"), Optional.empty(), Map.of("true", "16", "false", "0"))),

    /** In pieces of land with 16 blocks each, like the next one. */
    VIEW_DISTANCE(Group.PERFORMANCE, choice("10", "6", "10", "16"), property("view-distance", "view_distance")),
    SIMULATION_DISTANCE(Group.PERFORMANCE, choice("10", "5", "10", "15"),
            since("1.18", property("simulation-distance", "simulation_distance"))),
    /** In megabytes. What is possible depends on the computer. */
    MEMORY(Group.PERFORMANCE, number(0, 0, Integer.MAX_VALUE), version -> new Own()),

    NAME(Group.SERVER, new Form(Kind.TEXT, "", List.of(), 1, 40), version -> new Own()),
    /** What stands below the name in the list of servers in Minecraft. */
    MESSAGE(Group.SERVER, new Form(Kind.TEXT, "", List.of(), 0, 100), property("motd", "motd"));

    public enum Group {
        GAME, PEOPLE, PERFORMANCE, SERVER
    }

    public enum Kind {
        /** "true" or "false". */
        SWITCH,
        /** One of a few values. Somebody can still have set another one in the game or in a file. */
        CHOICE, NUMBER, TEXT
    }

    private static final Pattern WHOLE_NUMBER = Pattern.compile("\\d{1,9}");
    private static final Pattern ONE_LINE = Pattern.compile("[^\\p{Cntrl}]*");

    private final Group group;
    private final Form form;
    private final Function<MinecraftVersion, Place> place;

    Setting(Group group, Form form, Function<MinecraftVersion, Place> place) {
        this.group = group;
        this.form = form;
        this.place = place;
    }

    public Group group() {
        return group;
    }

    public Kind kind() {
        return form.kind();
    }

    public List<String> choices() {
        return form.choices();
    }

    Place in(MinecraftVersion version) {
        return place.apply(version);
    }

    /** What Minecraft does if nobody changes anything. Empty where that depends on more than the version. */
    String normal(MinecraftVersion version) {
        return this == COMMAND_BLOCKS && in(version) instanceof Property ? "false" : form.normal();
    }

    int min() {
        return form.min();
    }

    int max() {
        return form.max();
    }

    /** Whether somebody can choose this value. For a text, the limits count its letters. */
    boolean accepts(String value) {
        return switch (form.kind()) {
            case SWITCH, CHOICE -> form.choices().contains(value);
            case NUMBER -> WHOLE_NUMBER.matcher(value).matches() && isWithinLimits(Integer.parseInt(value));
            case TEXT -> ONE_LINE.matcher(value).matches() && isWithinLimits(value.length());
        };
    }

    private boolean isWithinLimits(int number) {
        return number >= form.min() && number <= form.max();
    }

    String fromMinecraft(Place place, String word) {
        return place.words().entrySet().stream()
                .filter(entry -> entry.getValue().equals(word))
                .map(Map.Entry::getKey)
                .findFirst()
                // Only one of the numbers behind a switch means off.
                .orElse(kind() == Kind.SWITCH && !place.words().isEmpty() ? "true" : word);
    }

    /** What a program has to send, as a program does not write a number or a switch as text. */
    Object forProgram(String word) {
        if (kind() == Kind.TEXT) {
            return word;
        }
        return WHOLE_NUMBER.matcher(word).matches() ? (Object) Integer.valueOf(word)
                : List.of("true", "false").contains(word) ? (Object) Boolean.valueOf(word) : word;
    }

    private record Form(Kind kind, String normal, List<String> choices, int min, int max) {
    }

    private static Form toggle(boolean normal) {
        return new Form(Kind.SWITCH, String.valueOf(normal), List.of("true", "false"), 0, 0);
    }

    private static Form choice(String normal, String... choices) {
        return new Form(Kind.CHOICE, normal, Arrays.asList(choices), 0, 0);
    }

    private static Form number(int normal, int min, int max) {
        return new Form(Kind.NUMBER, String.valueOf(normal), List.of(), min, max);
    }

    private static Function<MinecraftVersion, Place> property(String name) {
        return version -> new Property(name, Optional.empty(), Optional.empty(), Map.of());
    }

    private static Function<MinecraftVersion, Place> property(String name, String control) {
        return version -> new Property(name, Optional.of(control), Optional.empty(), Map.of());
    }

    /** All game rules got other names in 1.21.11. */
    private static Function<MinecraftVersion, Place> rule(String before, String after) {
        return version -> new Rule(version.isAtLeast("1.21.11") ? after : before, Map.of());
    }

    /** For what became a game rule in 1.21.9. */
    private static Function<MinecraftVersion, Place> untilRule(Function<MinecraftVersion, Place> before, String first,
            String after) {
        return version -> (version.isAtLeast("1.21.9") ? rule(first, after) : before).apply(version);
    }

    private static Function<MinecraftVersion, Place> since(String first, Function<MinecraftVersion, Place> place) {
        return version -> version.isAtLeast(first) ? place.apply(version) : new Nowhere();
    }
}
