package chunkyard.adapter.forge;

import java.net.URI;
import java.util.HashMap;
import java.util.HashSet;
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
    private static final String LATEST = "-latest";

    private final URI list;
    /** By version of Minecraft, with one of the endings behind it. */
    private final Memory<Map<String, String>> promoted = new Memory<>(FRESH, 1);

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
        return builds(RECOMMENDED).keySet();
    }

    @Override
    public Set<String> unfinished() {
        Set<String> unfinished = new HashSet<>(builds(LATEST).keySet());
        unfinished.removeAll(versions());
        return unfinished;
    }

    @Override
    public Build newest(String version) {
        return build(version, Optional.ofNullable(builds(RECOMMENDED).get(version))
                .or(() -> Optional.ofNullable(builds(LATEST).get(version)))
                .orElseThrow(() -> new ChunkyardException(ErrorCode.VERSION_UNKNOWN)));
    }

    /** By version of Minecraft. */
    private Map<String, String> builds(String ending) {
        Map<String, String> builds = new HashMap<>();
        ask(promoted, "the versions of Forge", () -> {
            Map<String, String> all = new HashMap<>();
            web.read(list).required("promos").forEachEntry((name, build) -> all.put(name, build.asString()));
            return all;
        }).forEach((name, build) -> {
            if (name.endsWith(ending)) {
                builds.put(name.substring(0, name.length() - ending.length()), build);
            }
        });
        return builds;
    }

    @Override
    String folder(String version, String name) {
        return "net/minecraftforge/forge/" + version + "-" + name;
    }
}
