package chunkyard.core.server;

import java.util.List;
import java.util.Optional;
import java.util.function.IntConsumer;

import chunkyard.core.server.ServerStatus.Step;

/**
 * Changes to the files of a server that wait for its next start. They are tried out with that start and taken back if the
 * server does not get through it. The server does not run during any of these calls except for {@link #worked}.
 */
public interface StartChanges {

    /** For servers whose changes nobody has to look after. */
    StartChanges NONE = new StartChanges() {
    };

    /**
     * Makes the changes. If that is not possible, the server starts as it was.
     *
     * @return the server as it is now, as it can have another version of Minecraft
     */
    default Server make(Server server, Progress progress) {
        return server;
    }

    /** Somebody can join, so the changes stay. */
    default void worked(Server server) {
    }

    /**
     * The server ended before anybody could join.
     *
     * @param log what it had to say
     * @return whether it is worth another try, because there is something to take back
     */
    default boolean failed(Server server, List<LogLine> log) {
        return false;
    }

    /**
     * Brings back what the server had before {@link #make}.
     *
     * @return the server as it was then
     */
    default Server takeBack(Server server, Progress progress) {
        return server;
    }

    /** The server got other files, so changes to the ones from before mean nothing anymore. */
    default void forget(ServerId server) {
    }

    /** Hears what is being done and how far it is, in percent. */
    @FunctionalInterface
    interface Progress {

        void reached(Step step);

        default IntConsumer with(Step.What what) {
            return with(what, Optional.empty());
        }

        /** @param version the other version of Minecraft that this is for */
        default IntConsumer with(Step.What what, Optional<String> version) {
            return percent -> reached(new Step(what, percent, version));
        }
    }
}
