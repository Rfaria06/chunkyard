package chunkyard.core.job;

/**
 * What came out of a job. Every kind of job only fills in what fits it, and the rest is zero.
 *
 * @param backups  how many were cleaned up or checked
 * @param damaged  how many of them cannot be used anymore
 * @param bytes    the size of the new backup, or how much was freed
 * @param newBytes how much of the new backup was not stored before
 * @param updates  how many were found. When looking for new versions of Minecraft, the servers that could get one
 */
public record JobResult(int backups, int damaged, long bytes, long newBytes, int updates) {

    public static final JobResult NOTHING = new JobResult(0, 0, 0, 0);

    public JobResult(int backups, int damaged, long bytes, long newBytes) {
        this(backups, damaged, bytes, newBytes, 0);
    }

    public static JobResult found(int updates) {
        return new JobResult(0, 0, 0, 0, updates);
    }
}
