package chunkyard.core.player.port;

import java.time.Instant;
import java.util.List;

import chunkyard.core.player.Profile;
import chunkyard.core.server.ServerId;

/**
 * The lists of people in a server's folder. A running server writes them when they change, but hardly ever reads them.
 * Every method but {@link #recent} can throw a {@link chunkyard.core.ChunkyardException} with {@code PLAYERS_UNREADABLE},
 * for example while the server is writing.
 */
public interface PlayerFiles {

    /** Who is on the allowlist. */
    List<Profile> allowed(ServerId server);

    void setAllowed(ServerId server, List<Profile> allowed);

    List<Operator> operators(ServerId server);

    void setOperators(ServerId server, List<Operator> operators);

    List<Banned> banned(ServerId server);

    void setBanned(ServerId server, List<Banned> banned);

    /** Whom the server has looked up in the last weeks, which includes everyone who joined. */
    List<Profile> recent(ServerId server);

    /** @param level 1 to 4 */
    record Operator(Profile profile, int level) {
    }

    record Banned(Profile profile, String reason, Instant since) {
    }
}
