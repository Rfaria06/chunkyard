package chunkyard.core.backup;

import java.util.List;

import chunkyard.core.job.JobNow;

/** What Chunkyard does again and again besides backups. */
public interface OtherTasks {

    List<ScheduledTask> tasks(List<JobNow> running);

    /** What needs somebody, apart from tasks that failed. */
    List<Attention> attention();
}
