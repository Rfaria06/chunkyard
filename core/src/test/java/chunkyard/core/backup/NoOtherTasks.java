package chunkyard.core.backup;

import java.util.List;

import chunkyard.core.job.JobNow;

final class NoOtherTasks implements OtherTasks {

    @Override
    public List<ScheduledTask> tasks(List<JobNow> running) {
        return List.of();
    }

    @Override
    public List<Attention> attention() {
        return List.of();
    }
}
