package chunkyard.core.server;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.MinecraftReleases;

public final class FakeReleases implements MinecraftReleases {

    boolean offline;
    int downloads;

    @Override
    public List<String> versions() {
        return List.of("26.4.1", "1.17.1", "1.12.2", "1.12.1", "1.8.9");
    }

    @Override
    public ServerProgram program(String version) {
        String program = "the program of " + version;
        return new ServerProgram(program, sha1(program), program.length(), version.startsWith("26") ? 25 : 8);
    }

    @Override
    public InputStream download(ServerProgram program) {
        if (offline) {
            throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED);
        }
        downloads++;
        return new ByteArrayInputStream(program.address().getBytes());
    }

    public static String sha1(String content) {
        return HexFormat.of().formatHex(CheckedDownload.digest("SHA-1").digest(content.getBytes(StandardCharsets.UTF_8)));
    }
}
