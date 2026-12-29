package chunkyard.core.mod;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import chunkyard.core.mod.StartFailure.Missing;
import chunkyard.core.server.LogLine;
import chunkyard.core.server.LogLine.Kind;

/** The lines are what real servers have printed, without what stands in front of them. */
class StartFailureTest {

    @Test
    void readsTheExplanationsOfFabric() {
        assertThat(reasons("""
                Incompatible mods found!
                A potential solution has been determined, this may resolve your problem:
                \t - Install melody, version 1.0.6 or later.
                More details:
                \t - Mod 'FancyMenu' (fancymenu) 3.9.14 requires version 1.0.6 or later of melody, which is missing!
                \tat net.fabricmc.loader.impl.FormattedException.ofLocalized(FormattedException.java:51)"""))
                .containsExactly("Mod 'FancyMenu' (fancymenu) 3.9.14 requires version 1.0.6 or later of melody, which is missing!");
    }

    @Test
    void findsMissingModsInTheLogOfForgeAndNeoForge() {
        assertThat(reasons("""
                Missing or unsupported mandatory dependencies:
                \tMod ID: 'core', Requested by: 'backpacks', Expected range: '[1.5.56,)', Actual version: '[MISSING]'
                Error during pre-loading phase: Mod backpacks requires core 1.5.56 or above
                Currently, core is not installed
                \t- Mod backpacks requires core 1.5.56 or above"""))
                .containsExactly("Mod backpacks requires core 1.5.56 or above");
        assertThat(reasons("""
                net.minecraftforge.fml.common.MissingModsException: Mod botania (Botania) requires [baubles@[1.5.2,)]"""))
                .containsExactly("Mod botania (Botania) requires [baubles@[1.5.2,)]");
    }

    @Test
    void findsModsThatForgeCouldNotLoad() {
        assertThat(reasons("""
                net.minecraftforge.fml.LoadingFailedException: Loading errors encountered: [
                \tCIT Resewn (citresewn) has failed to load correctly
                java.lang.NoClassDefFoundError: net/minecraft/client/renderer/texture/atlas/SpriteSource
                ]""")).containsExactly("CIT Resewn (citresewn) has failed to load correctly");
        assertThat(reasons("""
                net.minecraftforge.fml.common.LoaderExceptionModCrash: Caught exception from Trinkets and Baubles (xat)"""))
                .containsExactly("Caught exception from Trinkets and Baubles (xat)");
    }

    @Test
    void knowsWhichModsLookForTheGameOfAPlayer() {
        assertThat(new StartFailure(log("""
                \tCIT Resewn (citresewn) has failed to load correctly
                java.lang.NoClassDefFoundError: net/minecraft/client/renderer/texture/atlas/SpriteSource
                \tMagic (magic) has failed to load correctly
                java.lang.NullPointerException: null""")).onlyForPlayers()).containsExactly("citresewn");
        assertThat(new StartFailure(log("""
                java.lang.RuntimeException: Could not execute entrypoint stage 'main' due to errors, provided by 'zoom' at 'a.B'!
                \tat net.fabricmc.loader.impl.entrypoint.EntrypointUtils.lambda$invoke0$0(EntrypointUtils.java:51)
                Caused by: java.lang.RuntimeException: Cannot load class net.minecraft.class_310 in environment type SERVER"""))
                .onlyForPlayers()).containsExactly("zoom");
    }

    @Test
    void knowsWhichModsMissWhat() {
        assertThat(new StartFailure(log("""
                \t - Mod 'FancyMenu' (fancymenu) 3.9.14 requires version 1.0.6 or later of melody, which is missing!
                \t - Mod 'Riding' (immortal_riding) 1.0.0+1.20.1 requires any version of necronomicon, which is missing!
                \tMod ID: 'core', Requested by: 'backpacks', Expected range: '[1.5.56,)', Actual version: '[MISSING]'
                \tMod ID: 'minecraft', Requested by: 'old', Expected range: '[1.20]', Actual version: '1.21.1'
                net.minecraftforge.fml.common.MissingModsException: Mod botania (Botania) requires [baubles@[1.5.2,)]"""))
                .missing()).containsExactly(new Missing("melody", "fancymenu"), new Missing("necronomicon", "immortal_riding"),
                        new Missing("core", "backpacks"), new Missing("baubles", "botania"));
    }

    @Test
    void doesNotMakeAnythingUp() {
        assertThat(reasons("""
                Preparing level "world"
                java.net.BindException: Address already in use""")).isEmpty();
    }

    static List<LogLine> log(String lines) {
        return Stream.of(lines.split("\n")).map(line -> new LogLine(Instant.EPOCH, Kind.NORMAL, line)).toList();
    }

    private static List<String> reasons(String lines) {
        return new StartFailure(log(lines)).reasons();
    }
}
