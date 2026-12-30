package chunkyard.core.server.port;

import java.io.InputStream;
import java.io.OutputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import chunkyard.core.server.ServerId;

/**
 * Runs the Minecraft servers, each as a program of its own that only sees its own folder and keeps running when
 * Chunkyard does not. Every method can throw a {@link chunkyard.core.ChunkyardException} with
 * {@code SERVERS_CANNOT_RUN}, because Chunkyard also starts where no server can, or with {@code RUNTIME_REFUSED} if
 * only this one thing did not work.
 */
public interface ServerRuntime {

    /** The memory all servers share, in megabytes. */
    int memory();

    /** How many cores the processor has that all servers share. */
    int cores();

    boolean isRunning(ServerId server);

    /**
     * Returns as soon as the program runs. What an earlier run of the server left behind is cleared away.
     *
     * @param progress hears how much of Java is downloaded, in percent, if it has to be
     * @throws chunkyard.core.ChunkyardException with {@code PORT_TAKEN} if another program uses the port
     */
    void start(Launch launch, IntConsumer progress);

    /**
     * Runs a program in the server's folder until it ends, because the server could not run without it. What an earlier try
     * left behind is ended and cleared away first.
     *
     * @param launch   nobody can reach the program, whatever port this says
     * @param progress hears how much of Java is downloaded, in percent, if it has to be
     * @param output   hears everything that the program prints
     */
    RunEnd install(Launch launch, IntConsumer progress, Consumer<String> output) throws InterruptedException;

    /** For a server that does not listen to its console: tells the program to end, and ends it by force if it does not. */
    void stop(ServerId server, Duration patience);

    /** Clears away what the last run of a server left behind, because there will be no other. The server must not run. */
    void forget(ServerId server);

    /** Types a line into the server's console, or several with a line break between them. */
    void type(ServerId server, String line);

    /**
     * Passes on everything the newest run has printed and goes on until it ends. A run that is over is replayed
     * in the same way, and a server that never ran ends at once.
     */
    RunEnd follow(ServerId server, BiConsumer<Instant, String> output) throws InterruptedException;

    /** What a running server has used until now. */
    Usage usage(ServerId server);

    /** Connects to a port that the server only opens to itself. */
    Connection connect(ServerId server, int port);

    /** Bytes in both directions. */
    interface Connection extends AutoCloseable {

        /** Reading ends with an {@link java.io.IOException} if nothing arrives for a while. */
        InputStream in();

        OutputStream out();

        @Override
        void close();
    }

    /**
     * @param clock      goes on evenly from some moment before the server was started
     * @param processor  how long it has kept the processor busy. Several cores can work for it at once, so this can be
     *                   longer than it has been running
     * @param threads    whatever goes on side by side in it right now
     * @param memory     in bytes
     * @param mostMemory in bytes. The server is ended if it uses more
     */
    record Usage(Duration clock, Duration processor, List<Thread> threads, long memory, long mostMemory) {

        public Usage {
            threads = List.copyOf(threads);
        }

        /** @param name the start of it, as some systems leave out the rest. Several can have the same */
        public record Thread(long id, String name, Duration processor) {
        }
    }

    /**
     * @param port      where friends reach the server, which itself always listens on {@link #MINECRAFT_PORT}
     * @param memory    in megabytes. The server is ended if it uses more
     * @param arguments what comes after {@code java}
     */
    record Launch(ServerId server, int java, int memory, int port, List<String> arguments) {

        public static final int MINECRAFT_PORT = 25565;

        public Launch {
            arguments = List.copyOf(arguments);
        }
    }

    enum RunEnd {
        /** The program ended by itself and reported no error. */
        FINISHED, FAILED, OUT_OF_MEMORY
    }
}
