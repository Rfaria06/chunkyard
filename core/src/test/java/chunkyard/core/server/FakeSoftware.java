package chunkyard.core.server;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.ServerSoftware;

/** Consists of the program and one library, whose name says which build it is. */
public final class FakeSoftware implements ServerSoftware {

    private final ServerKind kind;
    /** Both kinds always have the same one. */
    public static volatile String build = "1";
    public static volatile boolean offline;
    public static volatile Set<String> versions;

    public FakeSoftware(ServerKind kind) {
        this.kind = kind;
        build = "1";
        offline = false;
        versions = Set.of("26.4.1", "1.17.1", "1.8.9", "26.4-rc-1");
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
    public Build newest(String version) {
        requireOnline();
        return new Build(build, "original.jar",
                List.of(part(kind.program()), part("libraries/library-" + build + ".jar")), List.of("-Dbuild=" + build));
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
