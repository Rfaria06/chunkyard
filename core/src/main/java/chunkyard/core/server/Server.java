package chunkyard.core.server;

/**
 * A Minecraft server as it was set up. What it is doing right now is its {@link ServerStatus}.
 *
 * @param java   the Java version it runs on
 * @param memory everything the server may use, in megabytes
 * @param port   where friends reach it
 * @param owner  the name of the person who created it
 * @param wanted whether it should be running, also after the computer was restarted
 */
public record Server(ServerId id, String name, World world, String version, int java, int memory, int port,
        JoinKey joinKey, String owner, boolean wanted) {

    Server wanted(boolean wanted) {
        return new Server(id, name, world, version, java, memory, port, joinKey, owner, wanted);
    }

    Server onPort(int port) {
        return new Server(id, name, world, version, java, memory, port, joinKey, owner, wanted);
    }
}
