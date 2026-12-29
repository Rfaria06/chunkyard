package chunkyard.adapter.formats;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import chunkyard.core.file.Mistake;
import chunkyard.core.mod.Friends;
import chunkyard.core.mod.port.JarReader.Label;
import chunkyard.core.server.ServerKind;

class FormatsTest {

    private final JarLabels labels = new JarLabels();
    private final ConfigSyntax syntax = new ConfigSyntax();

    @Test
    void readsWhatAModSaysAboutItself() throws IOException {
        assertThat(label(ServerKind.FABRIC, "fabric.mod.json", """
                {"id": "maps", "version": "1.2", "name": "Maps", "description": "Two
                lines"}""")).contains(new Label("Maps", "1.2", Friends.NEED_IT));
        assertThat(label(ServerKind.FABRIC, "fabric.mod.json", "{\"id\": \"maps\", \"environment\": \"server\"}"))
                .contains(new Label("maps", "", Friends.NOTHING));
        assertThat(label(ServerKind.PAPER, "plugin.yml", "name: Homes\nversion: 5.5\nmain: homes.Homes"))
                .contains(new Label("Homes", "5.5", Friends.NOTHING));
        assertThat(label(ServerKind.PAPER, "fabric.mod.json", "{}")).isEmpty();
        assertThat(labels.read(ServerKind.PAPER, new ByteArrayInputStream("no zip".getBytes(StandardCharsets.UTF_8))))
                .isEmpty();
    }

    private Optional<Label> label(ServerKind kind, String file, String content) throws IOException {
        ByteArrayOutputStream jar = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(jar)) {
            zip.putNextEntry(new ZipEntry("some/code.class"));
            zip.putNextEntry(new ZipEntry(file));
            zip.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return labels.read(kind, new ByteArrayInputStream(jar.toByteArray()));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            a.json  | {"a": 1}      | {"a": 1, "b": 2}
            a.json  | {"a": 1,} // x | {"a": 1, b: 2,}
            a.json5 | {a: 1}        | {a: 'x'}
            a.yml   | a: 1          | a: [1, 2]
            a.toml  | a = 1         | a = "x"
            a.txt   | a             | {[
            a.yml   | a: [          | b: [
            """)
    void lettingSomethingPassThatCanBeRead(String name, String before, String text) {
        assertThat(syntax.check(name, text, before)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            a.json  | {"a": 1} | {"a":;1,}   | 2
            a.json  |          | {"a": 1,;,} | 2
            a.yml   | a: 1     | a: 1;  b: 2 | 2
            a.toml  | a = 1    | a = 1;b =   | 2
            """)
    void findsTheLineWithTheMistake(String name, String before, String text, int line) {
        assertThat(syntax.check(name, text.replace(';', '\n'), before == null ? "" : before))
                .get().extracting(Mistake::line).isEqualTo(line);
    }
}
