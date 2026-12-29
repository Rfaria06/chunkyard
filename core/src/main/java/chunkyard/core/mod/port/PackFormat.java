package chunkyard.core.mod.port;

import java.io.IOException;
import java.io.OutputStream;

import chunkyard.core.mod.Pack;

/** Writes a pack so that the launchers of friends understand it. */
public interface PackFormat {

    void write(Pack pack, OutputStream out) throws IOException;
}
