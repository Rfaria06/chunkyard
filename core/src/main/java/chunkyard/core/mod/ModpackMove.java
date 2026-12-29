package chunkyard.core.mod;

import java.io.InputStream;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import chunkyard.core.server.Server;

/**
 * Everything that changes on a server when it gets a version of a modpack.
 *
 * @param next     the server as it is afterwards
 * @param build    of the software that loads the mods
 * @param pack     what the server is made from afterwards
 * @param changes  what becomes of its mods
 * @param jars     where the content of new mods comes from, by the name of their file
 * @param files    what else it gets, by where it belongs
 * @param gone     what else it loses
 * @param settings what the modpack wants to have in server.properties, for a server that has none yet
 */
record ModpackMove(Server next, String build, Modpack pack, Changes changes, Map<String, Supplier<InputStream>> jars,
        Map<String, NewFile> files, Set<String> gone, Map<String, String> settings) {

    /** @param checksum SHA-1 */
    record NewFile(String checksum, long size, Supplier<InputStream> source) {
    }
}
