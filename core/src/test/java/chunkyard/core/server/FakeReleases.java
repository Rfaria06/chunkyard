package chunkyard.core.server;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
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
        return new ServerProgram("the program of " + version, "", 21, version.startsWith("26") ? 25 : 8);
    }

    @Override
    public InputStream download(ServerProgram program) {
        if (offline) {
            throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED);
        }
        downloads++;
        return new ByteArrayInputStream(program.address().getBytes());
    }
}
