package chunkyard.adapter.curseforge;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import chunkyard.core.mod.Friends;
import chunkyard.core.mod.Maturity;
import chunkyard.core.server.MinecraftVersion;
import chunkyard.core.server.ServerKind;
import tools.jackson.databind.JsonNode;

/**
 * One file at CurseForge.
 *
 * @param project  the number of the mod or modpack that it is a version of
 * @param title    what people see. Often the name of the file
 * @param sha1     empty if it does not say
 * @param address  empty if its author does not let other programs download it
 * @param tags     the versions of the game that it is for, what loads it, and whether it is for players or servers
 * @param needs    the numbers of the projects that it does not work without
 * @param isUsable whether people should still get it
 */
record CurseFile(long project, long id, String title, String name, Maturity maturity, Instant published, String sha1,
        long size, Optional<String> address, Set<String> tags, List<Long> needs, List<Long> conflicts, boolean isUsable) {

    private static final int APPROVED = 4;
    private static final int RELEASED = 10;
    private static final int SHA1 = 1;
    private static final int REQUIRED = 3;
    private static final int INCOMPATIBLE = 5;
    /** By the name that its files have for it. */
    private static final Map<String, ServerKind> LOADERS = Map.of("Fabric", ServerKind.FABRIC, "NeoForge",
            ServerKind.NEOFORGE, "Forge", ServerKind.FORGE);

    static CurseFile of(JsonNode file) {
        int status = file.path("fileStatus").asInt(APPROVED);
        boolean isUsable = file.path("isAvailable").asBoolean(true) && (status == APPROVED || status == RELEASED)
                && !file.path("isServerPack").asBoolean(false) && !file.path("isEarlyAccessContent").asBoolean(false);
        String name = file.required("fileName").asString();
        return new CurseFile(file.required("modId").asLong(), file.required("id").asLong(),
                file.path("displayName").asString(name), name, maturityOf(file.path("releaseType").asInt(1)),
                Instant.parse(file.required("fileDate").asString()),
                file.path("hashes").valueStream().filter(hash -> hash.path("algo").asInt(0) == SHA1)
                        .map(hash -> hash.path("value").asString("")).findFirst().orElse(""),
                file.path("fileLength").asLong(0),
                Optional.of(file.path("downloadUrl").asString("")).filter(address -> !address.isEmpty()),
                file.path("gameVersions").valueStream().map(JsonNode::asString).collect(Collectors.toSet()),
                related(file, REQUIRED), related(file, INCOMPATIBLE), isUsable);
    }

    static Maturity maturityOf(int releaseType) {
        return switch (releaseType) {
            case 1 -> Maturity.RELEASE;
            case 2 -> Maturity.BETA;
            default -> Maturity.ALPHA;
        };
    }

    private static List<Long> related(JsonNode file, int relation) {
        return file.path("dependencies").valueStream().filter(other -> other.path("relationType").asInt(0) == relation)
                .map(other -> other.required("modId").asLong()).distinct().toList();
    }

    /** The newest version of the game that it is for, if it names several. */
    Optional<String> minecraft() {
        return tags.stream().filter(MinecraftVersion::isFinished).map(MinecraftVersion::new)
                .max(MinecraftVersion::compareTo).map(MinecraftVersion::name);
    }

    /** Empty if it does not say what loads it. */
    Optional<ServerKind> kind() {
        return LOADERS.entrySet().stream().filter(loader -> tags.contains(loader.getKey())).map(Map.Entry::getValue)
                .min(ServerKind::compareTo);
    }

    /** Many files do not say so, and then what the file itself says counts later. */
    Friends friends() {
        boolean forPlayers = tags.contains("Client");
        boolean forServers = tags.contains("Server");
        if (forPlayers == forServers) {
            return Friends.NEED_IT;
        }
        return forPlayers ? Friends.ONLY_THEY_USE_IT : Friends.NOTHING;
    }
}
