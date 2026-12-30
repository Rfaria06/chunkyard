package chunkyard.core.job;

/** Everything that takes longer than a person waits for an answer. */
public enum JobKind {
    BACK_UP, GO_BACK, CLEAN_UP, CHECK, DELETE_WORLD, LOOK_FOR_UPDATES, LOOK_FOR_VERSIONS, ARCHIVE, BRING_BACK,
    DELETE_SERVER
}
