package chunkyard.core.mod;

import java.util.List;

import chunkyard.core.ErrorCode;

/**
 * Why the last changes did not work out.
 *
 * @param takenBack whether the server got back what it had before. Otherwise they are still to be made, or nothing was
 *                  there to go back to
 * @param said      what the server had to say about it, one line for each problem
 */
public record Setback(ErrorCode problem, boolean takenBack, List<String> said) {
}
