package chunkyard.adapter.formats;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.jar.Attributes.Name;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import tools.jackson.dataformat.toml.TomlMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** Every mod and plugin has a file with its name in it, which the server reads as well. */
@ApplicationScoped
class JarLabels implements JarReader {

    private static final String FABRIC = "fabric.mod.json";
    private static final String NEOFORGE = "META-INF/neoforge.mods.toml";
    private static final String FORGE = "META-INF/mods.toml";
    /** Until Minecraft 1.12.2. */
    private static final String OLD_FORGE = "mcmod.info";

    /** Where it is, the best first. */
    private static final Map<ServerKind, List<String>> LABELS = Map.of(
            ServerKind.FABRIC, List.of(FABRIC),
            ServerKind.NEOFORGE, List.of(NEOFORGE, FORGE),
            ServerKind.FORGE, List.of(FORGE, OLD_FORGE),
            ServerKind.PAPER, List.of("paper-plugin.yml", "plugin.yml"));
    /** Far more than any of these files has. */
    private static final int MOST_BYTES = 1 << 20;

    private static final Pattern MOD_ID = Pattern.compile("(?m)^\\s*modId\\s*=\\s*[\"']([^\"']+)");
    /** What every mod for Forge and NeoForge says that it needs, together with where it needs it. */
    private static final List<String> THE_GAME = List.of("minecraft", "neoforge", "forge");

    /** Fabric is not strict about line breaks either. */
    private final ObjectMapper json = JsonMapper.builder().enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS).build();
    private final ObjectMapper yaml = new YAMLMapper();
    private final ObjectMapper toml = new TomlMapper();

    @Override
    public Optional<Label> read(ServerKind kind, InputStream jar) throws IOException {
        List<String> names = LABELS.getOrDefault(kind, List.of());
        Map<String, byte[]> found = new HashMap<>();
        ZipInputStream zip = new ZipInputStream(jar);
        for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
            if (names.contains(entry.getName()) || entry.getName().equals(JarFile.MANIFEST_NAME)) {
                found.put(entry.getName(), zip.readNBytes(MOST_BYTES));
            }
        }
        Optional<String> best = names.stream().filter(found::containsKey).findFirst();
        if (best.isEmpty()) {
            return Optional.empty();
        }
        byte[] label = found.get(best.get());
        try {
            return Optional.of(switch (best.get()) {
                case FABRIC -> ofMod(json.readTree(label));
                case FORGE, NEOFORGE -> ofForgeMod(label, found.get(JarFile.MANIFEST_NAME));
                case OLD_FORGE -> ofOldForgeMod(json.readTree(label));
                default -> ofPlugin(yaml.readTree(label));
            });
        } catch (JacksonException e) {
            throw new IOException(e);
        }
    }

    /** Most mods say that they belong everywhere, so what friends need is a guess to the safe side. */
    private static Label ofMod(JsonNode mod) {
        String id = mod.path("id").asString("");
        return new Label(id, mod.path("name").asString(id), mod.path("version").asString(""),
                switch (mod.path("environment").asString("*")) {
                    case "server" -> Friends.NOTHING;
                    case "client" -> Friends.ONLY_THEY_USE_IT;
                    default -> Friends.NEED_IT;
                });
    }

    /** @param manifest where the version often is. Null if the file has none */
    private Label ofForgeMod(byte[] label, byte[] manifest) throws IOException {
        JsonNode all;
        try {
            all = toml.readTree(label);
        } catch (JacksonException e) {
            // Forge is not as strict, and the server will have a name for it in any case.
            Matcher id = MOD_ID.matcher(new String(label, StandardCharsets.UTF_8));
            String name = id.find() ? id.group(1) : "";
            return new Label(name, name, "", Friends.NEED_IT);
        }
        JsonNode mod = all.path("mods").path(0);
        String id = mod.path("modId").asString("");
        String number = mod.path("version").asString("");
        if (number.contains("${")) {
            number = manifest == null ? "" : Optional.ofNullable(new Manifest(new ByteArrayInputStream(manifest))
                    .getMainAttributes().getValue(Name.IMPLEMENTATION_VERSION)).orElse("");
        }
        return new Label(id, mod.path("displayName").asString(id), number, friendsOf(all, mod, id));
    }

    private static Friends friendsOf(JsonNode all, JsonNode mod, String id) {
        boolean onlyInTheGame = all.path("dependencies").path(id).valueStream()
                .filter(needed -> THE_GAME.contains(needed.path("modId").asString("")))
                .anyMatch(needed -> needed.path("side").asString("").equalsIgnoreCase("CLIENT"));
        if (onlyInTheGame || all.path("clientSideOnly").asBoolean(false)) {
            return Friends.ONLY_THEY_USE_IT;
        }
        return switch (mod.path("displayTest").asString("")) {
            case "IGNORE_SERVER_VERSION" -> Friends.NOTHING;
            case "IGNORE_ALL_VERSION", "NONE" -> Friends.CAN_ADD_IT;
            default -> Friends.NEED_IT;
        };
    }

    /** A list, or an object with a list in it. */
    private static Label ofOldForgeMod(JsonNode label) {
        JsonNode mod = (label.isArray() ? label : label.path("modList")).path(0);
        String id = mod.path("modid").asString("");
        String number = mod.path("version").asString("");
        return new Label(id, mod.path("name").asString(id), number.contains("${") ? "" : number, Friends.NEED_IT);
    }

    private static Label ofPlugin(JsonNode plugin) {
        String name = plugin.path("name").asString("");
        return new Label(name, name, plugin.path("version").asString(""), Friends.NOTHING);
    }
}
