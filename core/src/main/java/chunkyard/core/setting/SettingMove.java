package chunkyard.core.setting;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import chunkyard.core.server.MinecraftVersion;
import chunkyard.core.server.Server;
import chunkyard.core.server.ServerProperties;
import chunkyard.core.setting.Place.Property;
import chunkyard.core.setting.Place.Rule;
import chunkyard.core.world.WorldShelf;

/**
 * Takes the settings of a server along to another version of Minecraft. The game does that itself for its game rules, also
 * when they get other names, but it forgets what became a game rule and was in server.properties before.
 */
public final class SettingMove {

    private final ServerProperties properties;
    private final WorldShelf shelf;

    public SettingMove(ServerProperties properties, WorldShelf shelf) {
        this.properties = properties;
        this.shelf = shelf;
    }

    /** What a modpack wants to have, for a server that nobody has set up yet. */
    public void adopt(Server server, Map<String, String> values) {
        Map<String, String> open = new HashMap<>(values);
        open.keySet().removeIf(name -> properties.get(server.id(), name).isPresent());
        properties.change(server.id(), open);
    }

    /** Every world gets them, because until now they counted for all worlds of the server. */
    public void carryOver(Server server, String version) {
        MinecraftVersion before = new MinecraftVersion(server.version());
        MinecraftVersion after = new MinecraftVersion(version);
        Map<String, String> waiting = new HashMap<>();
        for (Setting setting : Setting.values()) {
            if (setting.in(before) instanceof Property property && setting.in(after) instanceof Rule) {
                String value = properties.get(server.id(), property.name())
                        .map(word -> setting.fromMinecraft(property, word))
                        .filter(setting::accepts)
                        .orElseGet(() -> setting.normal(before));
                waiting.put(WorldShelf.WAITING_RULE + setting, value);
            }
        }
        if (!waiting.isEmpty()) {
            shelf.names(server.id()).forEach(world -> shelf.note(server.id(), world, waiting, Set.of()));
        }
    }
}
