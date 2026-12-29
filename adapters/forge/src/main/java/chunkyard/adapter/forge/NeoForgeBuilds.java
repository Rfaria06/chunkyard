package chunkyard.adapter.forge;

import java.net.URI;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerKind;
import chunkyard.internet.Memory;
import tools.jackson.databind.ObjectMapper;

/** NeoForge. The number of a build begins with the version of Minecraft that it is for. */
@Singleton
class NeoForgeBuilds extends InstallerBuilds {

    private static final URI REPOSITORY = URI.create("https://maven.neoforged.net/releases/");
    private static final URI LIST = URI.create(
            "https://maven.neoforged.net/api/maven/versions/releases/net/neoforged/neoforge");
    /** Leaves out betas and what was made for a snapshot. */
    private static final Pattern FINISHED = Pattern.compile("\\d+(?:\\.\\d+){2,3}");
    /** Until Minecraft 1.21.11, NeoForge left out the 1 in front of everything. */
    private static final Pattern OLD = Pattern.compile("(2[01])\\.(\\d+)\\.\\d+");
    /** For this version, NeoForge was still the same as Forge and had its name. */
    private static final String FIRST = "1.20.1";

    private final URI list;
    private final Memory<Map<String, String>> newest = new Memory<>(FRESH, 1);

    @Inject
    NeoForgeBuilds(ObjectMapper json) {
        this(json, REPOSITORY, LIST);
    }

    NeoForgeBuilds(ObjectMapper json, URI repository, URI list) {
        super(json, repository);
        this.list = list;
    }

    @Override
    public ServerKind kind() {
        return ServerKind.NEOFORGE;
    }

    @Override
    public Set<String> versions() {
        return newest().keySet();
    }

    @Override
    public Build newest(String version) {
        return build(version, Optional.ofNullable(newest().get(version))
                .orElseThrow(() -> new ChunkyardException(ErrorCode.VERSION_UNKNOWN)));
    }

    /** The newest finished build for every version of Minecraft that has one. */
    private Map<String, String> newest() {
        return ask(newest, "the versions of NeoForge", () -> {
            Map<String, String> builds = new HashMap<>();
            web.read(list).required("versions").valueStream()
                    .map(version -> version.asString())
                    .filter(version -> FINISHED.matcher(version).matches())
                    .sorted(Comparator.comparing(NeoForgeBuilds::numbers, Arrays::compare))
                    .forEach(version -> builds.put(minecraftOf(version), version));
            return builds;
        });
    }

    private static int[] numbers(String version) {
        return Pattern.compile("\\.").splitAsStream(version).mapToInt(Integer::parseInt).toArray();
    }

    /** 21.1.269 is for 1.21.1, 21.0.167 for 1.21, 26.1.2.130 for 26.1.2, and 26.2.0.95 for 26.2. */
    static String minecraftOf(String version) {
        Matcher old = OLD.matcher(version);
        String name = old.matches() ? "1." + old.group(1) + "." + old.group(2)
                : version.substring(0, version.lastIndexOf('.'));
        return name.endsWith(".0") ? name.substring(0, name.length() - 2) : name;
    }

    @Override
    String folder(String version, String name) {
        return version.equals(FIRST)
                ? "net/neoforged/forge/" + (name.startsWith(FIRST + "-") ? name : FIRST + "-" + name)
                : "net/neoforged/neoforge/" + name;
    }
}
