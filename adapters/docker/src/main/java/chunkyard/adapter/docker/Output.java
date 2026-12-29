package chunkyard.adapter.docker;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.function.BiConsumer;

import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.model.Frame;

/** Takes apart what Docker sends when it is asked for a log with times: the time, a space, and the printed line. */
final class Output extends ResultCallback.Adapter<Frame> {

    private final BiConsumer<Instant, String> reader;
    private Instant last;

    /** @param after leaves out everything up to this time, because it was read before the connection broke */
    Output(BiConsumer<Instant, String> reader, Instant after) {
        this.reader = reader;
        this.last = after;
    }

    Instant last() {
        return last;
    }

    @Override
    public void onNext(Frame frame) {
        String sent = new String(frame.getPayload(), StandardCharsets.UTF_8).stripTrailing();
        int space = sent.indexOf(' ');
        String time = space < 0 ? sent : sent.substring(0, space);
        Instant at;
        try {
            at = Instant.parse(time);
        } catch (DateTimeParseException e) {
            // The rest of a line that is too long for one piece.
            reader.accept(last, sent);
            return;
        }
        if (at.isAfter(last)) {
            last = at;
            reader.accept(at, space < 0 ? "" : sent.substring(space + 1));
        }
    }
}
