package chunkyard.core.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

class MinecraftVersionTest {

    @Test
    void knowsWhichCameFirst() {
        assertThat(Stream.of("26.4.1", "1.9", "1.21.11", "26.4", "1.21.9", "1.21").map(MinecraftVersion::new).sorted())
                .extracting(MinecraftVersion::name)
                .containsExactly("1.9", "1.21", "1.21.9", "1.21.11", "26.4", "26.4.1");
        assertThat(new MinecraftVersion("1.21.10").isAtLeast("1.21.9")).isTrue();
        assertThat(new MinecraftVersion("1.21.9").isAtLeast("1.21.9")).isTrue();
        assertThat(new MinecraftVersion("1.21.8").isAtLeast("1.21.9")).isFalse();
    }

    @Test
    void onlyFinishedVersionsHaveAPlace() {
        assertThat(List.of("26.5-snapshot-1", "24w10a", "1.21-pre1", "", "26")).noneMatch(MinecraftVersion::isFinished);
    }
}
