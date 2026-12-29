package chunkyard.bootstrap;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.IntStream;
import java.util.zip.ZipOutputStream;

import jakarta.enterprise.context.ApplicationScoped;

import chunkyard.core.mod.Friends;
import chunkyard.core.mod.Maturity;
import chunkyard.core.mod.ModpackContent;
import chunkyard.core.mod.ModpackContent.Item;
import chunkyard.core.mod.ModpackOffer;
import chunkyard.core.mod.ModpackRelease;
import chunkyard.core.mod.Release.Jar;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.Topic;
import chunkyard.core.mod.port.ModpackCatalog;
import chunkyard.core.server.ServerKind;
import io.quarkus.test.Mock;

/**
 * Two modpacks for NeoForge, so the tests need no Modrinth. Skyforge has the backpacks of {@link StandInCatalog}, and
 * shaders, which only a player has a use for. For Handmade, somebody has to download the maps by hand.
 */
@Mock
@ApplicationScoped
class StandInModpacks implements ModpackCatalog {

    static final String SKYFORGE = "skyforge";
    static final String HANDMADE = "handmade";
    private static final Instant FIRST = Instant.parse("2026-12-01T12:00:00Z");

    private volatile int newest = 1;

    /** From now on, there is one more version of Skyforge. */
    void publish() {
        newest = 2;
    }

    void reset() {
        newest = 1;
    }

    @Override
    public Source source() {
        return Source.MODRINTH;
    }

    @Override
    public List<ModpackOffer> search(Topic topic, Collection<String> minecraft, String words, int skip) {
        return List.of(offer(SKYFORGE, "Skyforge", 3), offer(HANDMADE, "Handmade", 1)).stream()
                .filter(offer -> topic != Topic.MAGIC)
                .filter(offer -> offer.project().contains(words)).toList();
    }

    private static ModpackOffer offer(String project, String name, int mods) {
        return new ModpackOffer(Source.MODRINTH, project, name, "About " + project, Optional.of("26.4"),
                OptionalInt.of(mods), 1234, page(project));
    }

    private static String page(String project) {
        return "https://packs.example.com/" + project;
    }

    @Override
    public List<ModpackRelease> releases(String project) {
        return IntStream.iterate(project.equals(SKYFORGE) ? newest : 1, number -> number > 0, number -> number - 1)
                .mapToObj(number -> release(project, number)).toList();
    }

    private ModpackRelease release(String project, int number) {
        byte[] file = file(project, number);
        return new ModpackRelease(Source.MODRINTH, project, project + "-" + number, "1." + number, Maturity.RELEASE,
                FIRST.plus(Duration.ofDays(number)), "26.4", ServerKind.NEOFORGE, page(project) + "/" + number,
                project + " " + number, StandInCatalog.checksum("SHA-1", file), file.length);
    }

    @Override
    public ModpackContent look(ModpackRelease release) {
        List<Item> items = new ArrayList<>();
        if (release.project().equals(HANDMADE)) {
            Item maps = mod("maps", 1);
            items.add(new Item(maps.path(), maps.checksum(), maps.size(), Optional.empty(), "https://example.com/maps",
                    true));
        } else {
            items.add(mod("backpacks", release.id().endsWith("1") ? 1 : 2));
            items.add(mod("library", 1));
            items.add(mod("shaders", 1));
        }
        return new ModpackContent(release.project().equals(HANDMADE) ? "Handmade" : "Skyforge", release.number(), "26.4",
                ServerKind.NEOFORGE, "8", items, List.of("overrides"));
    }

    private static Item mod(String project, int number) {
        Jar jar = StandInCatalog.release(project, number, Friends.NEED_IT, List.of()).jar();
        return new Item("mods/" + jar.name(), jar.sha1(), jar.size(), Optional.of(jar.address()), "", true);
    }

    /** As Modrinth has them, because friends get a changed copy of it if somebody adds a mod. */
    private static byte[] file(String project, int number) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            StandInCatalog.add(zip, "overrides/config/" + project + ".toml", "number = " + number);
            StandInCatalog.add(zip, "modrinth.index.json", """
                    {"files": [{"path": "mods/backpacks-1.%d.jar"}, {"path": "mods/shaders-1.1.jar"}]}""".formatted(number));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    @Override
    public String news(ModpackRelease release) {
        return "# News\n- **Bigger** islands";
    }

    @Override
    public Optional<byte[]> picture(String project) {
        return Optional.empty();
    }

    @Override
    public InputStream download(ModpackRelease release) {
        String[] parts = release.address().split(" ");
        return new ByteArrayInputStream(file(parts[0], Integer.parseInt(parts[1])));
    }

    @Override
    public InputStream download(Item item) {
        String[] parts = item.address().orElseThrow().split(" ");
        return new ByteArrayInputStream(StandInCatalog.jar(parts[0], Integer.parseInt(parts[1])));
    }
}
