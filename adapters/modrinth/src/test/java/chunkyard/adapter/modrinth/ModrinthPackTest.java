package chunkyard.adapter.modrinth;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.Test;

import chunkyard.core.mod.Friends;
import chunkyard.core.mod.Maturity;
import chunkyard.core.mod.Mod;
import chunkyard.core.mod.Pack;
import chunkyard.core.mod.Release;
import chunkyard.core.mod.Release.Jar;
import chunkyard.core.server.ServerKind;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class ModrinthPackTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void namesWhatModrinthHasAndBringsTheRest() throws IOException {
        Release release = new Release("maps", "2", "Maps", "1.2", Maturity.RELEASE, Instant.EPOCH, Friends.NEED_IT,
                List.of(), List.of(), "", new Jar("maps.jar", "https://cdn.modrinth.com/maps.jar", "aa", "bb", 7));
        Mod known = new Mod("maps-2.jar", "Maps", "1.2", Friends.NEED_IT, true, false, true, "aa", 7, Instant.ofEpochSecond(5),
                Optional.of(release));
        Mod own = new Mod("own.jar", "Own", "", Friends.CAN_ADD_IT, true, false, true, "cc", 3, Instant.ofEpochSecond(9),
                Optional.empty());
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        new ModrinthPack(json).write(new Pack("Frostbite", "26.3", ServerKind.FABRIC, "0.20.1", "play.example.com",
                List.of(new Pack.Part(known, true, InputStream::nullInputStream),
                        new Pack.Part(own, false, () -> new ByteArrayInputStream("own work".getBytes(
                                StandardCharsets.UTF_8))))), out);

        Map<String, byte[]> files = unzip(out.toByteArray());
        assertThat(files).containsOnlyKeys("client-overrides/mods/own.jar", "client-overrides/servers.dat",
                "modrinth.index.json");
        assertThat(files.get("client-overrides/mods/own.jar")).asString().isEqualTo("own work");
        // The kinds and lengths of NBT stand between the texts.
        assertThat(new String(files.get("client-overrides/servers.dat"), StandardCharsets.ISO_8859_1)).isEqualTo(
                "\n\0\0\t\0\7servers\n\0\0\0\1\b\0\4name\0\tFrostbite\b\0\2ip\0\20play.example.com\0\0");
        JsonNode index = json.readTree(files.get("modrinth.index.json"));
        assertThat(index).isEqualTo(json.readTree("""
                {"formatVersion": 1, "game": "minecraft", "versionId": "26.3-9", "name": "Frostbite",
                 "files": [{"path": "mods/maps-2.jar", "hashes": {"sha1": "aa", "sha512": "bb"},
                   "env": {"client": "required", "server": "required"},
                   "downloads": ["https://cdn.modrinth.com/maps.jar"], "fileSize": 7}],
                 "dependencies": {"minecraft": "26.3", "fabric-loader": "0.20.1"}}"""));
    }

    private static Map<String, byte[]> unzip(byte[] content) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(content))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                files.put(entry.getName(), zip.readAllBytes());
            }
        }
        return files;
    }
}
