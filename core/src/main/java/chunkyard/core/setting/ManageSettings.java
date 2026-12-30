package chunkyard.core.setting;

import java.time.InstantSource;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.mod.ModShelf;
import chunkyard.core.server.MemoryRange;
import chunkyard.core.server.MinecraftVersion;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerFleet;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.server.port.ServerControl;
import chunkyard.core.server.port.ServerRuntime;
import chunkyard.core.setting.Place.Command;
import chunkyard.core.setting.Place.Nowhere;
import chunkyard.core.setting.Place.Own;
import chunkyard.core.setting.Place.Property;
import chunkyard.core.setting.Place.Rule;
import chunkyard.core.setting.SettingNow.Applies;
import chunkyard.core.setting.port.SettingChanges;

/** How a server plays. Whatever a running server can follow without a restart, it follows right away. */
@UseCase
public final class ManageSettings {

    private static final int MOST_CHANGES = 50;

    private final ServerFleet fleet;
    private final ServerRuntime runtime;
    private final ServerProperties properties;
    private final ServerControl control;
    private final GameRules rules;
    private final ModShelf mods;
    private final SettingChanges changes;
    private final Diary diary;
    private final InstantSource clock;

    public ManageSettings(ServerFleet fleet, ServerRuntime runtime, ServerProperties properties, ServerControl control,
            GameRules rules, ModShelf mods, SettingChanges changes, Diary diary, InstantSource clock) {
        this.fleet = fleet;
        this.runtime = runtime;
        this.properties = properties;
        this.control = control;
        this.rules = rules;
        this.mods = mods;
        this.changes = changes;
        this.diary = diary;
        this.clock = clock;
    }

    /** Every setting that this version of Minecraft has. */
    public List<SettingNow> list(Actor actor, ServerId id) {
        actor.requireHelper(id);
        Server server = fleet.now(id).server();
        Map<Setting, String> ruleValues = rules.all(server);
        return Arrays.stream(Setting.values())
                .map(setting -> now(server, setting, ruleValues))
                .flatMap(Optional::stream)
                .toList();
    }

    /** Going back to an earlier value is a change like any other. */
    public List<SettingNow> change(Actor actor, ServerId id, Setting setting, String value) {
        actor.requireAdmin();
        Server server = fleet.now(id).server();
        boolean isRule = setting.in(new MinecraftVersion(server.version())) instanceof Rule;
        SettingNow before = now(server, setting, isRule ? rules.all(server) : Map.of())
                .orElseThrow(() -> new ChunkyardException(ErrorCode.SETTING_NOT_FOUND));
        String wanted = value.strip();
        if (!setting.accepts(wanted) || setting == Setting.MEMORY && !isPossible(before, Integer.parseInt(wanted))) {
            throw new ChunkyardException(ErrorCode.SETTING_INVALID);
        }
        if (!before.value().equals(wanted)) {
            apply(server, setting, before.value(), wanted);
            changes.add(id, new SettingChange(setting, before.value(), wanted, actor.name(), clock.instant()));
            diary.note(actor, server, What.SETTING_CHANGED, setting.name(), before.value(), wanted);
        }
        return list(actor, id);
    }

    /** Newest first. */
    public List<SettingChange> changes(Actor actor, ServerId server) {
        actor.requireHelper(server);
        return changes.of(fleet.now(server).server().id(), MOST_CHANGES);
    }

    private static boolean isPossible(SettingNow memory, int wanted) {
        return wanted >= memory.min() && wanted <= memory.max();
    }

    private Optional<SettingNow> now(Server server, Setting setting, Map<Setting, String> ruleValues) {
        MinecraftVersion version = new MinecraftVersion(server.version());
        String normal = setting == Setting.MESSAGE ? server.name() : setting.normal(version);
        boolean running = fleet.isRunning(server.id());
        return switch (setting.in(version)) {
            case Rule _ -> Optional.of(new SettingNow(setting, ruleValues.get(setting), normal, setting.min(),
                    setting.max(), applies(running, true), false));
            case Property property -> Optional.of(new SettingNow(setting,
                    properties.get(server.id(), property.name())
                            .map(word -> setting.fromMinecraft(property, word)).orElse(normal),
                    normal, setting.min(), setting.max(),
                    applies(running, property.command().isPresent()
                            || property.control().isPresent() && properties.control(server).isPresent()),
                    running && properties.isWaiting(server.id(), property.name())));
            case Own _ when setting == Setting.NAME -> Optional.of(new SettingNow(setting, server.name(), server.name(),
                    setting.min(), setting.max(), Applies.RIGHT_AWAY, false));
            case Own _ -> Optional.of(memory(server, running));
            case Nowhere _ -> Optional.empty();
        };
    }

    private SettingNow memory(Server server, boolean running) {
        MemoryRange possible;
        try {
            possible = MemoryRange.on(runtime.memory());
        } catch (ChunkyardException e) {
            // Nothing can run right now, and then it does not matter how much it could have.
            possible = new MemoryRange(server.memory(), server.memory(), server.memory());
        }
        return new SettingNow(Setting.MEMORY, String.valueOf(server.memory()), String.valueOf(mods.memoryFor(server, possible)),
                possible.min(), possible.max(), applies(running, false), fleet.isMemoryWaiting(server.id()));
    }

    private static Applies applies(boolean running, boolean followed) {
        return !running ? Applies.WITH_NEXT_START : followed ? Applies.RIGHT_AWAY : Applies.AFTER_RESTART;
    }

    private void apply(Server server, Setting setting, String before, String value) {
        switch (setting.in(new MinecraftVersion(server.version()))) {
            case Rule rule -> rules.change(server, setting, rule, value);
            case Property property -> change(server, setting, property, value);
            case Own _ when setting == Setting.NAME -> {
                fleet.rename(server.id(), value);
                Property message = (Property) Setting.MESSAGE.in(new MinecraftVersion(server.version()));
                // It says the name until somebody writes something else there.
                if (Objects.equals(properties.get(server.id(), message.name()).orElse(before), before)) {
                    change(server, Setting.MESSAGE, message, value);
                }
            }
            case Own _ -> fleet.giveMemory(server.id(), Integer.parseInt(value));
            case Nowhere _ -> throw new ChunkyardException(ErrorCode.SETTING_NOT_FOUND);
        }
    }

    private void change(Server server, Setting setting, Property property, String value) {
        ServerId id = server.id();
        String word = property.toMinecraft(value);
        Optional<ServerControl.Access> access = properties.control(server);
        Optional<Command> command = property.command();
        if (!fleet.awaitOnline(id)) {
            properties.change(id, Map.of(property.name(), word));
        } else if (property.control().isPresent() && access.isPresent()) {
            control.change(access.get(), property.control().get(), setting.forProgram(word));
            properties.isWritten(id, property.name());
            fleet.followSettings(id);
        } else if (command.isPresent()) {
            fleet.tell(id, command.get().with(value));
            if (command.get().written()) {
                properties.isWritten(id, property.name());
            } else {
                properties.isFollowed(id, property.name(), word);
            }
        } else {
            properties.change(id, Map.of(property.name(), word));
        }
    }
}
