package chunkyard.adapter.forge;

import java.net.URI;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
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
    /** Leaves out what was made for a snapshot. */
    private static final Pattern BUILD = Pattern.compile("\\d+(?:\\.\\d+){2,3}(?:-beta)?");
    private static final String BETA = "-beta";
    /** Until Minecraft 1.21.11, NeoForge left out the 1 in front of everything. */
    private static final Pattern OLD = Pattern.compile("(2[01])\\.(\\d+)\\.\\d+");
    /** For this version, NeoForge was still the same as Forge and had its name. */
    private static final String FIRST = "1.20.1";

    private final URI list;
    /** Every build, the oldest first. */
    private final Memory<List<String>> all = new Memory<>(FRESH, 1);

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
        return newest(true).keySet();
    }

    @Override
    public Set<String> unfinished() {
        Set<String> unfinished = new HashSet<>(newest(false).keySet());
        unfinished.removeAll(versions());
        return unfinished;
    }

    @Override
    public Build newest(String version) {
        return build(version, Optional.ofNullable(newest(true).get(version))
                .or(() -> Optional.ofNullable(newest(false).get(version)))
                .orElseThrow(() -> new ChunkyardException(ErrorCode.VERSION_UNKNOWN)));
    }

    /** The newest build for every version of Minecraft that has one. */
    private Map<String, String> newest(boolean finished) {
        Map<String, String> builds = new HashMap<>();
        ask(all, "the versions of NeoForge", () -> web.read(list).required("versions").valueStream()
                .map(version -> version.asString())
                .filter(version -> BUILD.matcher(version).matches())
                .sorted(Comparator.comparing(NeoForgeBuilds::numbers, Arrays::compare))
                .toList()).stream()
                .filter(version -> !version.endsWith(BETA) || !finished)
                .forEach(version -> builds.put(minecraftOf(version), version));
        return builds;
    }

    private static int[] numbers(String version) {
        return Pattern.compile("\\.").splitAsStream(version.replace(BETA, "")).mapToInt(Integer::parseInt).toArray();
    }

    /** 21.1.269 is for 1.21.1, 21.0.167 for 1.21, 26.1.2.130 for 26.1.2, and 26.2.0.95 for 26.2. */
    static String minecraftOf(String build) {
        String version = build.replace(BETA, "");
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
