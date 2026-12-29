package chunkyard.core.mod;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.Playground;
import chunkyard.core.mod.ModpackContent.Item;
import chunkyard.core.mod.port.ModpackCatalog;
import chunkyard.core.server.CheckedDownload;
import chunkyard.core.server.FakeReleases;
import chunkyard.core.server.ServerKind;

/** One modpack with several versions. The content of every file is its address. */
final class FakeModpacks implements ModpackCatalog {

    static final String PROJECT = "skyforge";

    private final List<ModpackRelease> releases = new ArrayList<>();
    private final Map<String, ModpackContent> contents = new HashMap<>();
    private final Map<String, byte[]> archives = new HashMap<>();
    volatile boolean downloadsFail;
    volatile boolean offline;

    /**
     * @param items     what is downloaded one by one
     * @param overrides what is in the file of the modpack, by path. The one for servers begins with "server:"
     */
    ModpackRelease offers(int number, String minecraft, List<Item> items, Map<String, String> overrides) {
        ByteArrayOutputStream archive = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(archive)) {
            for (Map.Entry<String, String> file : overrides.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey().startsWith("server:")
                        ? "server-overrides/" + file.getKey().substring("server:".length()) : "overrides/" + file.getKey()));
                zip.write(file.getValue().getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String id = "release-" + number;
        archives.put(id, archive.toByteArray());
        contents.put(id, new ModpackContent("Skyforge", "1." + number, minecraft, ServerKind.NEOFORGE, "build-" + number,
                items, List.of("overrides", "server-overrides")));
        ModpackRelease release = new ModpackRelease(source(), PROJECT, id, "1." + number, Maturity.RELEASE,
                Playground.START.plus(Duration.ofDays(number)), minecraft, ServerKind.NEOFORGE,
                "https://packs.example.com/" + id, id,
                HexFormat.of().formatHex(CheckedDownload.digest("SHA-1").digest(archive.toByteArray())), archive.size());
        releases.addFirst(release);
        return release;
    }

    static Item mod(String project, int number) {
        return item("mods/" + project + "-" + number + ".jar", project + " " + number, true);
    }

    static Item item(String path, String content, boolean forServers) {
        return new Item(path, FakeReleases.sha1(content), content.length(), Optional.of(content), "", forServers);
    }

    /** Its author wants that people download it themselves. */
    static Item byHand(String path, String content) {
        return new Item(path, FakeReleases.sha1(content), content.length(), Optional.empty(),
                "https://packs.example.com/" + path, true);
    }

    @Override
    public Source source() {
        return Source.MODRINTH;
    }

    @Override
    public List<ModpackOffer> search(Topic topic, Collection<String> minecraft, String words, int skip) {
        return releases.stream().skip(skip).limit(1).map(release -> new ModpackOffer(source(), PROJECT, "Skyforge",
                words, Optional.of(release.minecraft()), OptionalInt.of(contents.get(release.id()).items().size()), 7,
                release.page())).toList();
    }

    @Override
    public List<ModpackRelease> releases(String project) {
        if (offline) {
            throw new ChunkyardException(ErrorCode.MODS_UNREACHABLE);
        }
        return project.equals(PROJECT) ? List.copyOf(releases) : List.of();
    }

    @Override
    public ModpackContent look(ModpackRelease release) {
        return contents.get(release.id());
    }

    @Override
    public String news(ModpackRelease release) {
        return "What is new in " + release.number();
    }

    @Override
    public Optional<byte[]> picture(String project) {
        return Optional.empty();
    }

    @Override
    public InputStream download(ModpackRelease release) {
        if (downloadsFail) {
            throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED);
        }
        return new ByteArrayInputStream(archives.get(release.id()));
    }

    @Override
    public InputStream download(Item item) {
        return new ByteArrayInputStream(item.address().orElseThrow().getBytes(StandardCharsets.UTF_8));
    }
}
