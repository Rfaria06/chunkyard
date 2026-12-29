package chunkyard.core.server;

import java.util.Optional;

/**
 * How well a server has been running over the last minute.
 *
 * @param processor   how busy the one part of the game is that everything else waits for, in percent of the most it can be.
 *                    Minecraft does nearly all that happens in a world one after the other, so it can be at its limit while
 *                    most of the computer's processor has nothing to do
 * @param ofComputer  how much of the computer's whole processor the server uses, in percent
 * @param memory      how much it uses, in megabytes. Java keeps what it once had, so this rarely goes down
 * @param mostMemory  how much it can use before it is ended, in megabytes. Another amount can wait for its next start
 * @param memoryShort whether it has to work hard to make room in its memory, or is about to be ended for using too much
 * @param speed       how fast time goes by in the game, in percent of what it should
 * @param trouble     what slows it down. Empty while it is running well
 */
public record Health(int processor, int ofComputer, int memory, int mostMemory, boolean memoryShort, int speed,
        Optional<Trouble> trouble) {

    public enum Trouble {
        /** The game has more to do than it can get done in time. */
        PROCESSOR,
        /** It is short of memory, and making room takes the time it needs for the game. */
        MEMORY,
        /** It has enough of both and still waits, for the disk or because other programs keep the computer busy. */
        COMPUTER
    }
}
