package chunkyard.core.job;

import java.time.Instant;
import java.util.Optional;

import chunkyard.core.ErrorCode;

/** @param problem why it failed, only after a failure */
public record JobEnd(Instant at, Outcome outcome, Optional<ErrorCode> problem, JobResult result) {

    public enum Outcome {
        DONE, FAILED,
        /** Somebody did not want to wait for the end. */
        STOPPED
    }
}
