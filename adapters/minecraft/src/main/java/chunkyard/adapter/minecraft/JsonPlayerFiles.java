package chunkyard.adapter.minecraft;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

import jakarta.enterprise.context.ApplicationScoped;

import org.jboss.logging.Logger;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.player.PlayerId;
import chunkyard.core.player.Profile;
import chunkyard.core.player.port.PlayerFiles;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerFolders;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** The files have not changed since Minecraft 1.7.6. */
@ApplicationScoped
class JsonPlayerFiles implements PlayerFiles {

    private static final Logger LOG = Logger.getLogger(JsonPlayerFiles.class);
    private static final String ALLOWED = "whitelist.json";
    private static final String OPERATORS = "ops.json";
    private static final String BANNED = "banned-players.json";
    private static final String RECENT = "usercache.json";

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z");
    /** What Minecraft writes if nobody gives a reason. */
    private static final String NO_REASON = "Banned by an operator.";

    private final ServerFolders folders;
    private final ObjectMapper json;

    JsonPlayerFiles(ServerFolders folders, ObjectMapper json) {
        this.folders = folders;
        this.json = json;
    }

    @Override
    public List<Profile> allowed(ServerId server) {
        return read(server, ALLOWED, JsonPlayerFiles::profile);
    }

    @Override
    public void setAllowed(ServerId server, List<Profile> allowed) {
        write(server, ALLOWED, allowed, this::fill);
    }

    @Override
    public List<Operator> operators(ServerId server) {
        return read(server, OPERATORS, entry -> new Operator(profile(entry), entry.path("level").asInt(4)));
    }

    @Override
    public void setOperators(ServerId server, List<Operator> operators) {
        write(server, OPERATORS, operators, (operator, entry) -> {
            fill(operator.profile(), entry);
            entry.put("level", operator.level());
            entry.put("bypassesPlayerLimit", false);
        });
    }

    @Override
    public List<Banned> banned(ServerId server) {
        return read(server, BANNED, entry -> {
            String reason = entry.path("reason").asString("");
            return new Banned(profile(entry), reason.equals(NO_REASON) ? "" : reason,
                    time(entry.path("created").asString("")));
        });
    }

    @Override
    public void setBanned(ServerId server, List<Banned> banned) {
        write(server, BANNED, banned, (ban, entry) -> {
            fill(ban.profile(), entry);
            entry.put("created", TIME.format(ban.since().atOffset(ZoneOffset.UTC)));
            entry.put("source", "Server");
            entry.put("expires", "forever");
            entry.put("reason", ban.reason().isEmpty() ? NO_REASON : ban.reason());
        });
    }

    @Override
    public List<Profile> recent(ServerId server) {
        try {
            return read(server, RECENT, JsonPlayerFiles::profile);
        } catch (ChunkyardException e) {
            return List.of();
        }
    }

    private static Profile profile(JsonNode entry) {
        return new Profile(new PlayerId(UUID.fromString(entry.required("uuid").asString())),
                entry.required("name").asString());
    }

    private void fill(Profile profile, ObjectNode entry) {
        entry.put("uuid", profile.id().toString());
        entry.put("name", profile.name());
    }

    private static Instant time(String written) {
        try {
            return OffsetDateTime.parse(written, TIME).toInstant();
        } catch (DateTimeParseException e) {
            return Instant.EPOCH;
        }
    }

    /** Skips what makes no sense, as one broken entry must not hide everybody else. */
    private <T> List<T> read(ServerId server, String file, Function<JsonNode, T> reader) {
        // Before its first start, a server has none of them.
        String content = folders.read(server, file).orElse("[]");
        try {
            JsonNode entries = json.readTree(content);
            if (!entries.isArray()) {
                throw new ChunkyardException(ErrorCode.PLAYERS_UNREADABLE);
            }
            return entries.valueStream().map(entry -> {
                try {
                    return reader.apply(entry);
                } catch (JacksonException | IllegalArgumentException e) {
                    LOG.debugf(e, "An entry in %s of the server %s makes no sense", file, server);
                    return null;
                }
            }).filter(Objects::nonNull).toList();
        } catch (JacksonException e) {
            LOG.debugf(e, "The file %s of the server %s cannot be read", file, server);
            throw new ChunkyardException(ErrorCode.PLAYERS_UNREADABLE, e);
        }
    }

    private <T> void write(ServerId server, String file, List<T> all, BiConsumer<T, ObjectNode> filler) {
        ArrayNode entries = json.createArrayNode();
        all.forEach(one -> filler.accept(one, entries.addObject()));
        folders.write(server, file, json.writerWithDefaultPrettyPrinter().writeValueAsString(entries));
    }
}
