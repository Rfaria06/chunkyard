package chunkyard.core.player.port;

import java.util.Optional;

import chunkyard.core.player.Profile;

/** Everybody who has Minecraft. Every method can throw {@code MINECRAFT_UNREACHABLE}. */
public interface Profiles {

    /** @param name upper and lower case do not matter, and the answer has it as its owner writes it */
    Optional<Profile> find(String name);

    /** The picture that a player wears, as a PNG. Empty if there is nobody with this name. */
    Optional<byte[]> skin(String name);
}
