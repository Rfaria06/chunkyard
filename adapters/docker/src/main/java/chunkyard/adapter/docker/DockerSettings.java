package chunkyard.adapter.docker;

import java.nio.file.Path;

/**
 * @param dataFolder  where Chunkyard keeps its files. The folder of each server is in {@code servers} inside of it
 * @param inContainer whether Chunkyard itself runs in Docker, where a path means something else than on the computer
 */
record DockerSettings(Path dataFolder, boolean inContainer) {

    /** The adapter that fills the folders uses the same place. */
    Path folderOf(Object server) {
        return dataFolder.resolve("servers").resolve(server.toString());
    }
}
