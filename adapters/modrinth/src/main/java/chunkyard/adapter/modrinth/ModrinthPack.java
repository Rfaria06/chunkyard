package chunkyard.adapter.modrinth;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import jakarta.enterprise.context.ApplicationScoped;

import chunkyard.core.mod.Friends;
import chunkyard.core.mod.Pack;
import chunkyard.core.mod.Pack.Base;
import chunkyard.core.mod.Pack.Part;
import chunkyard.core.mod.Release;
import chunkyard.core.mod.Release.Jar;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.port.PackFormat;
import chunkyard.core.server.ServerKind;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Modrinth's format for packs, which most launchers understand. It names the mods, and the launcher downloads them. Only
 * what Modrinth does not know is in the pack itself.
 */
@ApplicationScoped
class ModrinthPack implements PackFormat {

    /** Goes over the files of the game as it is. */
    private static final String EXTRAS = "client-overrides/";
    private static final String FOR_SERVERS = "server-overrides/";
    private static final String FOR_ALL = "overrides/";
    /** The list of servers in the game. */
    private static final String SERVERS = EXTRAS + "servers.dat";
    static final String INDEX = "modrinth.index.json";
    /** What the format calls the software that loads the mods. */
    static final Map<ServerKind, String> LOADERS = Map.of(ServerKind.FABRIC, "fabric-loader",
            ServerKind.NEOFORGE, "neoforge", ServerKind.FORGE, "forge");

    private final ObjectMapper json;

    ModrinthPack(ObjectMapper json) {
        this.json = json;
    }

    @Override
    public void write(Pack pack, OutputStream out) throws IOException {
        ZipOutputStream zip = new ZipOutputStream(out);
        List<Object> files = new ArrayList<>();
        if (pack.modpack().isPresent()) {
            files.addAll(copy(pack.modpack().get(), zip));
        }
        for (Part part : pack.parts()) {
            Optional<Release> known = part.mod().release().filter(release -> release.source() == Source.MODRINTH);
            if (known.isPresent()) {
                files.add(describe(part, known.get().jar()));
            } else {
                zip.putNextEntry(new ZipEntry((!pack.address().isEmpty() ? EXTRAS
                        : part.mod().friends() == Friends.NOTHING ? FOR_SERVERS : FOR_ALL) + "mods/" + part.mod().file()));
                try (InputStream content = part.content().get()) {
                    content.transferTo(zip);
                }
            }
        }
        if (!pack.address().isEmpty()) {
            zip.putNextEntry(new ZipEntry(SERVERS));
            zip.write(serverList(pack));
        }
        zip.putNextEntry(new ZipEntry(INDEX));
        Map<String, Object> index = new LinkedHashMap<>();
        index.put("formatVersion", 1);
        index.put("game", "minecraft");
        index.put("versionId", pack.minecraft() + "-" + pack.parts().stream().map(part -> part.mod().modified())
                .max(Comparator.naturalOrder()).map(changed -> changed.getEpochSecond()).orElse(0L));
        index.put("name", pack.name());
        index.put("files", files);
        index.put("dependencies", Map.of("minecraft", pack.minecraft(), LOADERS.get(pack.kind()), pack.software()));
        zip.write(json.writeValueAsBytes(index));
        zip.finish();
    }

    /** Everything stays as the makers of the modpack want it. Only what the server does without is missing. */
    private List<JsonNode> copy(Base modpack, ZipOutputStream out) throws IOException {
        List<JsonNode> files = new ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(modpack.content().get())) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                String name = entry.getName();
                if (name.equals(INDEX)) {
                    json.readTree(in.readAllBytes()).required("files").valueStream()
                            .filter(file -> !modpack.without().contains(file.required("path").asString()))
                            .forEach(files::add);
                } else if (!entry.isDirectory() && !name.equals(SERVERS)
                        && !modpack.without().contains(name.substring(name.indexOf('/') + 1))) {
                    out.putNextEntry(new ZipEntry(name));
                    in.transferTo(out);
                }
            }
        }
        return files;
    }

    private static Map<String, Object> describe(Part part, Jar jar) {
        return Map.of(
                "path", "mods/" + part.mod().file(),
                "hashes", Map.of("sha1", jar.sha1(), "sha512", jar.sha512()),
                "env", Map.of("client", part.needed() ? "required"
                        : part.mod().friends() == Friends.NOTHING ? "unsupported" : "optional", "server", "required"),
                "downloads", List.of(jar.address()),
                "fileSize", jar.size());
    }

    /** So that the server is in the list of the game already. The format is NBT, which only needs a few of its types here. */
    private static byte[] serverList(Pack pack) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream file = new DataOutputStream(bytes);
        int end = 0;
        int text = 8;
        int list = 9;
        int compound = 10;
        file.writeByte(compound);
        file.writeUTF("");
        file.writeByte(list);
        file.writeUTF("servers");
        file.writeByte(compound);
        file.writeInt(1);
        file.writeByte(text);
        file.writeUTF("name");
        file.writeUTF(pack.name());
        file.writeByte(text);
        file.writeUTF("ip");
        file.writeUTF(pack.address());
        file.writeByte(end);
        file.writeByte(end);
        return bytes.toByteArray();
    }
}
