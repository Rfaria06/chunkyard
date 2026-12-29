package chunkyard.adapter.forge;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.ServerSoftware;
import chunkyard.internet.Memory;
import chunkyard.internet.RemoteZip;
import chunkyard.internet.Web;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * What Forge and NeoForge have in common. Both change Minecraft's own program, which nobody may pass on, so every server
 * has to do that itself with their installer. It downloads what it needs for that and checks it.
 */
abstract class InstallerBuilds implements ServerSoftware {

    static final Duration FRESH = Duration.ofMinutes(15);
    private static final int MOST_BUILDS = 200;

    private static final String INSTALLER = ".chunkyard/installer.jar";
    /** Stands in front of every step that changes Minecraft. Those take the most time. */
    private static final String STEP = "MainClass: ";
    private static final List<String> LEFT_OVERS = List.of(INSTALLER, "installer.jar.log", "run.sh", "run.bat",
            "user_jvm_args.txt", "README.txt");
    /** Everything that Java has to know to start the server, since Minecraft 1.17. */
    private static final String ARGUMENTS = "unix_args.txt";

    final Web web;
    private final ObjectMapper json;
    private final URI repository;
    /** A build never changes. */
    private final Memory<Build> builds = new Memory<>(Duration.ofDays(1), MOST_BUILDS);

    InstallerBuilds(ObjectMapper json, URI repository) {
        this.json = json;
        this.repository = repository;
        this.web = new Web(json);
    }

    /** Where a build is in the repository, such as net/example/forge/1.2.3. The installer uses the same folder. */
    abstract String folder(String version, String name);

    @Override
    public final Build build(String version, String name) {
        return ask(builds, version + " " + name, () -> look(version, name));
    }

    private Build look(String version, String name) throws IOException {
        String folder = folder(version, name);
        String[] way = folder.split("/");
        URI address = repository.resolve(
                folder + "/" + way[way.length - 2] + "-" + way[way.length - 1] + "-installer.jar");
        long size = web.size(address);
        RemoteZip zip = new RemoteZip(web, address, size);
        JsonNode profile = json.readTree(zip.read("install_profile.json")
                .orElseThrow(() -> new IOException(address + " is no installer")));
        long steps = profile.path("processors").valueStream()
                .filter(step -> !step.has("sides") || step.get("sides").valueStream()
                        .anyMatch(side -> side.asString().equals("server")))
                .count();
        Installer installer = new Installer(new Part(INSTALLER, address.toString(), checksum(address), size),
                List.of("-jar", INSTALLER, "--installServer"), STEP, (int) steps + 1,
                zip.names().contains("data/" + ARGUMENTS)
                        ? List.of("@libraries/" + folder + "/" + ARGUMENTS)
                        : List.of("-jar", programOf(profile)),
                LEFT_OVERS);
        return new Build(name, minecraftOf(profile, version), List.of(), List.of(), Optional.of(installer));
    }

    /** What the installer makes for a Minecraft before 1.17. */
    private static String programOf(JsonNode profile) {
        if (profile.has("install")) {
            return profile.get("install").required("filePath").asString();
        }
        String[] library = profile.required("path").asString().split(":");
        return library[1] + "-" + library[2] + ".jar";
    }

    /** Where the installer looks for Minecraft before it downloads it itself. */
    private static String minecraftOf(JsonNode profile, String version) {
        return profile.path("serverJarPath").asString("minecraft_server.{MINECRAFT_VERSION}.jar")
                .replace("{LIBRARY_DIR}", "libraries")
                .replace("{MINECRAFT_VERSION}", version);
    }

    private String checksum(URI address) throws IOException {
        try (InputStream checksum = web.get(URI.create(address + ".sha256"))) {
            return new String(checksum.readNBytes(64), StandardCharsets.US_ASCII);
        }
    }

    @Override
    public final InputStream download(Part part) {
        try {
            return web.get(URI.create(part.address()));
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED, e);
        }
    }

    static <T> T ask(Memory<T> memory, String about, Memory.Question<T> question) {
        try {
            return memory.get(about, question);
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.SOFTWARE_UNREACHABLE, e);
        }
    }
}
