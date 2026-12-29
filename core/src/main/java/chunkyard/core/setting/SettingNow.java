package chunkyard.core.setting;

/**
 * A setting as it is on one server.
 *
 * @param normal  what it is if nobody changes it
 * @param min     only for a number, and for a text the fewest letters, like the next one
 * @param waiting whether the running server still follows the value from before
 */
public record SettingNow(Setting setting, String value, String normal, int min, int max, Applies applies,
        boolean waiting) {

    /** When a change counts. */
    public enum Applies {
        RIGHT_AWAY, AFTER_RESTART,
        /** The server is off. */
        WITH_NEXT_START
    }
}
