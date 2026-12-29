package chunkyard.core.mod;

/** What friends have to do about a mod, so that they can play on a server that has it. */
public enum Friends {
    /** They cannot join without it. */
    NEED_IT,
    /** They can join without it, and get something extra with it. */
    CAN_ADD_IT,
    NOTHING,
    /** It only does something in their own game, so a server has no use for it. */
    ONLY_THEY_USE_IT
}
