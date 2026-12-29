package chunkyard.core.server;

import java.util.List;

/** Hears about everything that happens on the servers. The calls must return at once, as they hold the server up. */
public interface ServerWatcher {

    void changed(ServerNow now);

    /** The newest lines of the console that is being watched. They replace all lines that came before. */
    void console(List<LogLine> lines);

    void line(LogLine line);
}
