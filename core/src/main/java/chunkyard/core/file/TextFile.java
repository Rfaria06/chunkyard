package chunkyard.core.file;

import java.time.Instant;
import java.util.List;

/**
 * The text in a file.
 *
 * @param state   stands for exactly this text. Has to be sent along with a new one, to notice if somebody else has changed
 *                the file meanwhile
 * @param cut     whether the beginning is missing, because the file is too long
 * @param earlier when it was changed here, newest first. What was in it before each of these changes is kept
 */
public record TextFile(String path, String text, String state, boolean readOnly, boolean cut, List<Instant> earlier) {
}
