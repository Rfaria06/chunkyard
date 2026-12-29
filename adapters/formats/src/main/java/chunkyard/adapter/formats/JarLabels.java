package chunkyard.adapter.formats;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import jakarta.enterprise.context.ApplicationScoped;

import chunkyard.core.mod.Friends;
import chunkyard.core.mod.port.JarReader;
import chunkyard.core.server.ServerKind;
import tools.jackson.core.JacksonException;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** Every mod and plugin has a file with its name in it, which the server reads as well. */
@ApplicationScoped
class JarLabels implements JarReader {

    /** Where it is, the best first. */
    private static final Map<ServerKind, List<String>> LABELS = Map.of(
            ServerKind.FABRIC, List.of("fabric.mod.json"),
            ServerKind.PAPER, List.of("paper-plugin.yml", "plugin.yml"));
    /** Far more than any of these files has. */
    private static final int MOST_BYTES = 1 << 20;

    /** Fabric is not strict about line breaks either. */
    private final ObjectMapper json = JsonMapper.builder().enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS).build();
    private final ObjectMapper yaml = new YAMLMapper();

    @Override
    public Optional<Label> read(ServerKind kind, InputStream jar) throws IOException {
        List<String> names = LABELS.getOrDefault(kind, List.of());
        Map<String, byte[]> found = new HashMap<>();
        ZipInputStream zip = new ZipInputStream(jar);
        for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
            if (names.contains(entry.getName())) {
                found.put(entry.getName(), zip.readNBytes(MOST_BYTES));
            }
        }
        Optional<String> best = names.stream().filter(found::containsKey).findFirst();
        if (best.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(kind == ServerKind.FABRIC
                    ? ofMod(json.readTree(found.get(best.get())))
                    : ofPlugin(yaml.readTree(found.get(best.get()))));
        } catch (JacksonException e) {
            throw new IOException(e);
        }
    }

    /** Most mods say that they belong everywhere, so what friends need is a guess to the safe side. */
    private static Label ofMod(JsonNode mod) {
        String id = mod.path("id").asString("");
        return new Label(mod.path("name").asString(id), mod.path("version").asString(""),
                switch (mod.path("environment").asString("*")) {
                    case "server" -> Friends.NOTHING;
                    case "client" -> Friends.ONLY_THEY_USE_IT;
                    default -> Friends.NEED_IT;
                });
    }

    private static Label ofPlugin(JsonNode plugin) {
        return new Label(plugin.path("name").asString(""), plugin.path("version").asString(""), Friends.NOTHING);
    }
}
