package chunkyard.internet;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.jboss.logging.Logger;

/**
 * Keeps answers for a while, so that nobody is asked the same again and again. While a service does not answer, what it
 * said before still counts.
 */
public final class Memory<T> {

    private static final Logger LOG = Logger.getLogger(Memory.class);

    private final Duration fresh;
    private final Map<String, Answer<T>> answers;

    /** @param most how many answers are kept. The ones that nobody has needed for the longest time go first */
    public Memory(Duration fresh, int most) {
        this.fresh = fresh;
        this.answers = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Answer<T>> eldest) {
                return size() > most;
            }
        };
    }

    /** @throws IOException if there is no answer and never was one */
    public T get(String about, Question<T> question) throws IOException {
        Answer<T> known;
        synchronized (answers) {
            known = answers.get(about);
        }
        if (known != null && known.at().plus(fresh).isAfter(Instant.now())) {
            return known.answer();
        }
        try {
            T answer = question.ask();
            put(about, answer);
            return answer;
        } catch (IOException | RuntimeException e) {
            if (known == null) {
                throw e instanceof IOException failed ? failed : new IOException(e);
            }
            LOG.warnf(e, "Nobody says anything new about %s, so what was said before still counts", about);
            return known.answer();
        }
    }

    /** For an answer that came along with another one. */
    public void put(String about, T answer) {
        synchronized (answers) {
            answers.put(about, new Answer<>(answer, Instant.now()));
        }
    }

    @FunctionalInterface
    public interface Question<T> {
        T ask() throws IOException;
    }

    private record Answer<T>(T answer, Instant at) {
    }
}
