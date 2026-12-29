package chunkyard.core.server;

import java.time.Instant;

/** One line of a server's log, without the time and thread that Minecraft puts in front. */
public record LogLine(Instant at, Kind kind, String text) {

    public enum Kind {
        NORMAL, CHAT, JOINED, ADVANCEMENT, WARNING, ERROR,
        /** Not from the server, but what somebody typed into its console here. */
        COMMAND
    }
}
