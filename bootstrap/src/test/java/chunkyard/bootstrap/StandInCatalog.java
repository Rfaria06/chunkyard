package chunkyard.bootstrap;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import jakarta.enterprise.context.ApplicationScoped;

import chunkyard.core.mod.Friends;
import chunkyard.core.mod.Maturity;
import chunkyard.core.mod.Offer;
import chunkyard.core.mod.Release;
import chunkyard.core.mod.Release.Jar;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.port.ModCatalog;
import chunkyard.core.server.ServerKind;
import io.quarkus.test.Mock;

/**
 * Five mods, so the tests need no Modrinth. The stand-in server does not start with the broken one, and neither with the
 * glass for Minecraft 26.4.1, for which there are no maps yet.
 */
@Mock
@ApplicationScoped
class StandInCatalog implements ModCatalog {

    private static final Instant FIRST = Instant.parse("2026-12-01T12:00:00Z");

    private static final List<Release> NEWEST = List.of(
            release("backpacks", 2, Friends.NEED_IT, List.of("library")),
            release("library", 1, Friends.CAN_ADD_IT, List.of()),
            release("maps", 1, Friends.NOTHING, List.of()),
            release("glass", 1, Friends.NOTHING, List.of()),
            release("broken", 1, Friends.NEED_IT, List.of()));

    static Release release(String project, int number, Friends friends, List<String> needs) {
        byte[] content = jar(project, number);
        String name = project.substring(0, 1).toUpperCase(Locale.ROOT) + project.substring(1);
        return new Release(project, project + "-" + number, name, "1." + number, Maturity.RELEASE,
                FIRST.plus(Duration.ofDays(number)), friends, needs, List.of(), "https://example.com/" + project,
                new Jar(project + "-1." + number + ".jar", project + " " + number, checksum("SHA-1", content),
                        checksum("SHA-512", content), content.length));
    }

    /** Says about itself what real ones for Fabric and for NeoForge do. */
    static byte[] jar(String project, int number) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            add(zip, "fabric.mod.json", """
                    {"schemaVersion": 1, "id": "%s", "name": "My %1$s", "version": "1.%d"}
                    """.formatted(project, number));
            add(zip, "META-INF/neoforge.mods.toml", """
                    [[mods]]
                    modId = "%s"
                    displayName = "My %1$s"
                    version = "1.%d"
                    """.formatted(project, number));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    /** Always comes to the same bytes. */
    static void add(ZipOutputStream zip, String path, String content) throws IOException {
        ZipEntry entry = new ZipEntry(path);
        entry.setTime(0);
        zip.putNextEntry(entry);
        zip.write(content.getBytes(StandardCharsets.UTF_8));
    }

    static String checksum(String algorithm, byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public Source source() {
        return Source.MODRINTH;
    }

    @Override
    public List<Offer> search(Target target, String words, int skip) {
        return NEWEST.stream()
                .filter(release -> release.project().contains(words))
                .map(release -> new Offer(release.project(), release.name(), "About " + release.project(),
                        Optional.of(release.friends()), 1234, release.page()))
                .toList();
    }

    @Override
    public Optional<Release> newest(Target target, String project) {
        boolean newestMinecraft = target.version().equals("26.4.1");
        if (newestMinecraft && project.equals("maps")) {
            return Optional.empty();
        }
        Optional<Release> newest = NEWEST.stream().filter(release -> release.project().equals(project)).findFirst();
        return newestMinecraft && project.equals("glass") ? newest.map(StandInCatalog::broken) : newest;
    }

    /** By the name of its file, the stand-in server knows that it should not start with it. */
    private static Release broken(Release release) {
        Jar jar = release.jar();
        return new Release(release.project(), "broken", release.name(), "2.0", release.maturity(),
                release.published().plus(Duration.ofDays(1)), release.friends(), release.needs(), release.conflicts(),
                release.page(), new Jar("broken-glass.jar", jar.address(), jar.sha1(), jar.sha512(), jar.size()));
    }

    /** Also knows the first version of the backpacks, and shaders, which are only in a modpack. */
    @Override
    public Map<String, Release> recognise(ServerKind kind, Collection<String> sha1s) {
        Map<String, Release> found = new HashMap<>();
        Stream.concat(NEWEST.stream(), Stream.of(release("backpacks", 1, Friends.NEED_IT, List.of("library")),
                        release("shaders", 1, Friends.ONLY_THEY_USE_IT, List.of())))
                .filter(release -> sha1s.contains(release.jar().sha1()))
                .forEach(release -> found.put(release.jar().sha1(), release));
        return found;
    }

    @Override
    public Map<String, Release> fitting(Target target, Collection<Release> releases) {
        Map<String, Release> fitting = new HashMap<>();
        releases.forEach(release -> newest(target, release.project())
                .ifPresent(newest -> fitting.put(newest.project(), newest)));
        return fitting;
    }

    @Override
    public String news(String release) {
        return "# News\n- **Bigger** backpacks";
    }

    @Override
    public Optional<byte[]> picture(String project) {
        return project.equals("maps") ? Optional.of("<svg/>".getBytes(StandardCharsets.UTF_8)) : Optional.empty();
    }

    @Override
    public InputStream download(Jar jar) {
        String[] parts = jar.address().split(" ");
        return new ByteArrayInputStream(jar(parts[0], Integer.parseInt(parts[1])));
    }
}
