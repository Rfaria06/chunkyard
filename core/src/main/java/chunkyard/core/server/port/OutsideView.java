package chunkyard.core.server.port;

import java.util.Optional;

/** Somebody on the internet who looks at a server the way friends do. */
public interface OutsideView {

    /**
     * Can take some seconds.
     *
     * @throws chunkyard.core.ChunkyardException with {@code OUTSIDE_UNREACHABLE} if nobody out there answers
     */
    Sight look(String host, int port);

    /**
     * @param reached whether a server has answered
     * @param leadsTo the number that the name of the host stands for on the internet, if it is known there
     */
    record Sight(boolean reached, Optional<String> leadsTo) {
    }
}
