package chunkyard.bootstrap;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import chunkyard.core.player.PlayerId;
import chunkyard.core.player.Profile;
import chunkyard.core.player.port.Profiles;
import io.quarkus.test.Mock;

/** Everybody has Minecraft except for "nobody", so the tests need no Mojang. The stand-in server has the same ids. */
@Mock
@ApplicationScoped
class StandInProfiles implements Profiles {

    @Override
    public Optional<Profile> find(String name) {
        String written = name.toLowerCase(Locale.ROOT);
        UUID id = UUID.nameUUIDFromBytes(written.getBytes(StandardCharsets.UTF_8));
        return written.equals("nobody") ? Optional.empty() : Optional.of(new Profile(new PlayerId(id), written));
    }

    @Override
    public Optional<byte[]> skin(String name) {
        return Optional.empty();
    }
}
