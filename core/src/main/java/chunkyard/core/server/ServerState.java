package chunkyard.core.server;

public enum ServerState {
    /** Not running, and nobody expects it to. */
    OFF,
    /** What it needs is being downloaded. */
    PREPARING,
    /** It runs, but nobody can join yet. */
    STARTING,
    ONLINE,
    STOPPING,
    /** It should be running and is not. The problem in the status says why. */
    FAILED
}
