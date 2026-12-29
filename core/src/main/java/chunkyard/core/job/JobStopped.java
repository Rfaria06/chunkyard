package chunkyard.core.job;

/** Ends the work of a job that somebody has stopped. */
final class JobStopped extends RuntimeException {

    JobStopped() {
        super("Somebody stopped this job", null, false, false);
    }
}
