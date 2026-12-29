package chunkyard.core.server;

/** What a Minecraft server prints. */
public final class LogLines {

    public static final String DONE = info("Done (3.210s)! For help, type \"help\"");

    private LogLines() {
    }

    public static String info(String text) {
        return "[12:00:00] [Server thread/INFO]: " + text;
    }
}
