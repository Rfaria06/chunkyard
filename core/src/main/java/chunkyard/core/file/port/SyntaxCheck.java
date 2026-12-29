package chunkyard.core.file.port;

import java.util.Optional;

import chunkyard.core.file.Mistake;

/** Knows the formats that config files are written in. */
public interface SyntaxCheck {

    /**
     * Finds out whether a program could still read a file.
     *
     * @param name   of the file, whose end says what format it is
     * @param before what was in the file until now. If that makes no sense either, the format is a special one, and then
     *               nobody can say what a mistake is
     */
    Optional<Mistake> check(String name, String text, String before);
}
