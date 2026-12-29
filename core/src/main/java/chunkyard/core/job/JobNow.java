package chunkyard.core.job;

/** A job together with how far it is, in percent. */
public record JobNow(Job job, int percent) {
}
