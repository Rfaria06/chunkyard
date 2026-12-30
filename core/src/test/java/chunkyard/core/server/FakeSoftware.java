package chunkyard.core.server;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.ServerSoftware;

/** Consists of the program and one library, whose name says which build it is. For NeoForge, an installer makes them. */
public final class FakeSoftware implements ServerSoftware {

    private final ServerKind kind;
    /** Both kinds always have the same one. */
    public static volatile String build = "1";
    public static volatile boolean offline;
    public static volatile Set<String> versions;
    public static volatile Set<String> unfinished;

    public FakeSoftware(ServerKind kind) {
        this.kind = kind;
        build = "1";
        offline = false;
        versions = Set.of("26.4.1", "1.17.1", "1.8.9", "26.4-rc-1");
        unfinished = Set.of();
    }

    @Override
    public ServerKind kind() {
        return kind;
    }

    @Override
    public Set<String> versions() {
        requireOnline();
        return versions;
    }

    @Override
    public Set<String> unfinished() {
        requireOnline();
        return unfinished;
    }

    @Override
    public Build newest(String version) {
        return build(version, build);
    }

    @Override
    public Build build(String version, String name) {
        requireOnline();
        Part library = part("libraries/library-" + name + ".jar");
        return kind.program().map(program -> new Build(name, "original.jar", List.of(part(program), library),
                List.of("-Dbuild=" + name)))
                .orElseGet(() -> new Build(name, "original.jar", List.of(library), List.of(),
                        Optional.of(new Installer(part("installer.jar"), List.of("-jar", "installer.jar"), "Step: ", 4,
                                List.of("@libraries/arguments-" + name + ".txt"), List.of("installer.jar", "run.sh")))));
    }

    private Part part(String path) {
        String content = path + " of " + kind + " " + build;
        return new Part(path, content, FakeReleases.sha1(content), content.length());
    }

    @Override
    public InputStream download(Part part) {
        requireOnline();
        return new ByteArrayInputStream(part.address().getBytes(StandardCharsets.UTF_8));
    }

    private static void requireOnline() {
        if (offline) {
            throw new ChunkyardException(ErrorCode.SOFTWARE_UNREACHABLE);
        }
    }
}
