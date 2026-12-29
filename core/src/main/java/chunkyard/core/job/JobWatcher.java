package chunkyard.core.job;

/** Hears about every job when it starts, gets further and ends. The call must return at once, as it holds the job up. */
public interface JobWatcher {

    void changed(JobNow now);
}
