package chunkyard.adapter.forge;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerKind;
import chunkyard.internet.Memory;
import tools.jackson.databind.ObjectMapper;

/** Forge. Its makers recommend one build for most versions of Minecraft, and only those count as finished here. */
@Singleton
class ForgeBuilds extends InstallerBuilds {

    private static final URI REPOSITORY = URI.create("https://maven.minecraftforge.net/");
    private static final URI LIST = URI.create(
            "https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json");
    private static final String RECOMMENDED = "-recommended";

    private final URI list;
    private final Memory<Map<String, String>> recommended = new Memory<>(FRESH, 1);

    @Inject
    ForgeBuilds(ObjectMapper json) {
        this(json, REPOSITORY, LIST);
    }

    ForgeBuilds(ObjectMapper json, URI repository, URI list) {
        super(json, repository);
        this.list = list;
    }

    @Override
    public ServerKind kind() {
        return ServerKind.FORGE;
    }

    @Override
    public Set<String> versions() {
        return recommended().keySet();
    }

    @Override
    public Build newest(String version) {
        return build(version, Optional.ofNullable(recommended().get(version))
                .orElseThrow(() -> new ChunkyardException(ErrorCode.VERSION_UNKNOWN)));
    }

    /** By version of Minecraft. */
    private Map<String, String> recommended() {
        return ask(recommended, "the versions of Forge", () -> {
            Map<String, String> builds = new HashMap<>();
            web.read(list).required("promos").forEachEntry((name, build) -> {
                if (name.endsWith(RECOMMENDED)) {
                    builds.put(name.substring(0, name.length() - RECOMMENDED.length()), build.asString());
                }
            });
            return builds;
        });
    }

    @Override
    String folder(String version, String name) {
        return "net/minecraftforge/forge/" + version + "-" + name;
    }
}
