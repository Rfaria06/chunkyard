package chunkyard.core.file;

/**
 * Where a config file cannot be read anymore.
 *
 * @param line counts from 1
 * @param what in the words of the program that reads it
 */
public record Mistake(int line, String what) {
}
