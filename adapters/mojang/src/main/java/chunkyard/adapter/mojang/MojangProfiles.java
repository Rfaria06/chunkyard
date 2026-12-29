package chunkyard.adapter.mojang;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.player.PlayerId;
import chunkyard.core.player.Profile;
import chunkyard.core.player.port.Profiles;
import chunkyard.internet.Memory;
import chunkyard.internet.Memory.Question;
import chunkyard.internet.Web;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Mojang only answers a few hundred questions in ten minutes, so every answer is kept for a while. */
@ApplicationScoped
class MojangProfiles implements Profiles {

    private static final URI NAMES = URI.create("https://api.minecraftservices.com/minecraft/profile/lookup/name/");
    private static final URI PROFILES = URI.create("https://sessionserver.mojang.com/session/minecraft/profile/");
    private static final URI SKINS = URI.create("https://textures.minecraft.net/");
    /** Far more than any skin has. */
    private static final int MOST_BYTES = 1 << 20;

    private static final int MOST_ANSWERS = 1000;

    private final Web web;
    private final ObjectMapper json;
    private final URI names;
    private final URI profiles;
    private final URI skins;
    private final Memory<Optional<Profile>> found = new Memory<>(Duration.ofMinutes(10), MOST_ANSWERS);
    private final Memory<Optional<byte[]>> worn = new Memory<>(Duration.ofHours(12), MOST_ANSWERS);

    @Inject
    MojangProfiles(ObjectMapper json) {
        this(json, NAMES, PROFILES, SKINS);
    }

    MojangProfiles(ObjectMapper json, URI names, URI profiles, URI skins) {
        this.web = new Web(json);
        this.json = json;
        this.names = names;
        this.profiles = profiles;
        this.skins = skins;
    }

    @Override
    public Optional<Profile> find(String name) {
        return ask(found, name, () -> {
            Optional<JsonNode> answer = web.findJson(names.resolve(name));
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
        return ask(worn, name, () -> {
            Optional<Profile> who = find(name);
            if (who.isEmpty()) {
                return Optional.empty();
            }
            Optional<JsonNode> profile = web.findJson(profiles.resolve(who.get().id().toString().replace("-", "")));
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

    private static <T> T ask(Memory<T> memory, String name, Question<T> question) {
        try {
            return memory.get(name.toLowerCase(Locale.ROOT), question);
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.MINECRAFT_UNREACHABLE, e);
        }
    }
}
