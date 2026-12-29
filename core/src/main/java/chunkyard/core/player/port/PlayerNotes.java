package chunkyard.core.player.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import chunkyard.core.player.PlayerId;
import chunkyard.core.player.Profile;
import chunkyard.core.server.ServerId;

/** What Chunkyard remembers about people because no file of the server says it. */
public interface PlayerNotes {

    List<Note> of(ServerId server);

    /** Never goes back in time, because a log can be read a second time. */
    void seen(ServerId server, Profile who, Instant at);

    void bannedUntil(ServerId server, Profile who, Optional<Instant> end);

    /** Every ban that has to end, on all servers. */
    List<BanEnd> endingBefore(Instant time);

    record Note(Profile profile, Optional<Instant> lastSeen, Optional<Instant> bannedUntil) {
    }

    record BanEnd(ServerId server, PlayerId player) {
    }
}
