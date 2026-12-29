package chunkyard.adapter.mojang;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.player.PlayerId;
import chunkyard.core.player.Profile;
import chunkyard.core.player.port.Profiles;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Mojang only answers a few hundred questions in ten minutes, so every answer is kept for a while. */
@ApplicationScoped
class MojangProfiles implements Profiles {

    private static final Logger LOG = Logger.getLogger(MojangProfiles.class);
    private static final URI NAMES = URI.create("https://api.minecraftservices.com/minecraft/profile/lookup/name/");
    private static final URI PROFILES = URI.create("https://sessionserver.mojang.com/session/minecraft/profile/");
    private static final URI SKINS = URI.create("https://textures.minecraft.net/");
    /** Far more than any skin has. */
    private static final int MOST_BYTES = 1 << 20;

    private final Web web = new Web();
    private final ObjectMapper json;
    private final URI names;
    private final URI profiles;
    private final URI skins;
    private final Memory<Profile> found = new Memory<>(Duration.ofMinutes(10));
    private final Memory<byte[]> worn = new Memory<>(Duration.ofHours(12));

    @Inject
    MojangProfiles(ObjectMapper json) {
        this(json, NAMES, PROFILES, SKINS);
    }

    MojangProfiles(ObjectMapper json, URI names, URI profiles, URI skins) {
        this.json = json;
        this.names = names;
        this.profiles = profiles;
        this.skins = skins;
    }

    @Override
    public Optional<Profile> find(String name) {
        return found.get(name, () -> {
            Optional<JsonNode> answer = read(names.resolve(name));
            return answer.map(profile -> new Profile(id(profile.required("id").asString()),
                    profile.required("name").asString()));
        });
    }

    /** Mojang leaves out the dashes. */
    private static PlayerId id(String written) {
        return new PlayerId(UUID.fromString(written.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5")));
    }

    @Override
    public Optional<byte[]> skin(String name) {
        return worn.get(name, () -> {
            Optional<Profile> who = find(name);
            if (who.isEmpty()) {
                return Optional.empty();
            }
            Optional<JsonNode> profile = read(profiles.resolve(who.get().id().toString().replace("-", "")));
            Optional<URI> address = profile.flatMap(this::addressOfSkin);
            if (address.isEmpty()) {
                return Optional.empty();
            }
            try (InputStream picture = web.get(address.get())) {
                return Optional.of(picture.readNBytes(MOST_BYTES));
            }
        });
    }

    /** Mojang still writes the address without encryption. Only its path counts, so that it leads nowhere else. */
    private Optional<URI> addressOfSkin(JsonNode profile) {
        return profile.path("properties").valueStream()
                .filter(property -> property.path("name").asString("").equals("textures"))
                .map(property -> json.readTree(Base64.getDecoder().decode(property.path("value").asString(""))))
                .map(textures -> textures.path("textures").path("SKIN").path("url").asString(""))
                .filter(url -> !url.isEmpty())
                .map(url -> skins.resolve(URI.create(url).getPath()))
                .findFirst();
    }

    private Optional<JsonNode> read(URI address) throws IOException {
        Optional<InputStream> answer = web.find(address);
        if (answer.isEmpty()) {
            return Optional.empty();
        }
        try (InputStream content = answer.get()) {
            return Optional.of(json.readTree(content));
        }
    }

    @FunctionalInterface
    private interface Question<T> {
        Optional<T> ask() throws IOException;
    }

    /** While Mojang does not answer, what it said before still counts. */
    private static final class Memory<T> {

        private static final int MOST = 1000;

        private final Duration fresh;
        private final Map<String, Answer<T>> answers = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Answer<T>> eldest) {
                return size() > MOST;
            }
        };

        Memory(Duration fresh) {
            this.fresh = fresh;
        }

        Optional<T> get(String name, Question<T> question) {
            String key = name.toLowerCase(Locale.ROOT);
            Answer<T> known;
            synchronized (answers) {
                known = answers.get(key);
            }
            if (known != null && known.at().plus(fresh).isAfter(Instant.now())) {
                return known.answer();
            }
            try {
                Optional<T> answer = question.ask();
                synchronized (answers) {
                    answers.put(key, new Answer<>(answer, Instant.now()));
                }
                return answer;
            } catch (IOException | JacksonException | IllegalArgumentException e) {
                if (known == null) {
                    throw new ChunkyardException(ErrorCode.MINECRAFT_UNREACHABLE, e);
                }
                LOG.warnf(e, "Mojang does not say anything about %s, so what it said before still counts", name);
                return known.answer();
            }
        }
    }

    private record Answer<T>(Optional<T> answer, Instant at) {
    }
}
