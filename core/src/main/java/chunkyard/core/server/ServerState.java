package chunkyard.core.server;

public enum ServerState {
    /** Not running, and nobody expects it to. */
    OFF,
    /** What it needs is being downloaded, and what waited for its next start is being changed. */
    PREPARING,
    /** It runs, but nobody can join yet. */
    STARTING,
    ONLINE,
    STOPPING,
    /** Its files are being replaced with the ones from a backup. */
    GOING_BACK,
    /** It is about to be archived or deleted. */
    LEAVING,
    /** It should be running and is not. The problem in the status says why. */
    FAILED
}
