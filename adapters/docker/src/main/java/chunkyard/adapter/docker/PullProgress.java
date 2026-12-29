package chunkyard.adapter.docker;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntConsumer;

import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.model.PullResponseItem;
import com.github.dockerjava.api.model.ResponseItem.ProgressDetail;

/** An image comes in several parts, and their sizes only become known along the way. The percentage never goes back. */
final class PullProgress extends ResultCallback.Adapter<PullResponseItem> {

    private final IntConsumer percent;
    private final Map<String, Long> sizes = new HashMap<>();
    private final Map<String, Long> loaded = new HashMap<>();
    private int highest;
    private String problem;

    PullProgress(IntConsumer percent) {
        this.percent = percent;
    }

    /** Null if everything went well. Docker reports a failed download in the middle of a successful answer. */
    String problem() {
        return problem;
    }

    @Override
    public void onNext(PullResponseItem item) {
        if (item.getErrorDetail() != null) {
            problem = item.getErrorDetail().getMessage();
        }
        ProgressDetail detail = item.getProgressDetail();
        if ("Downloading".equals(item.getStatus()) && detail != null && detail.getTotal() != null) {
            sizes.put(item.getId(), detail.getTotal());
            loaded.put(item.getId(), detail.getCurrent());
        } else if ("Download complete".equals(item.getStatus())) {
            loaded.put(item.getId(), sizes.getOrDefault(item.getId(), 0L));
        }
        long size = sizes.values().stream().mapToLong(Long::longValue).sum();
        if (size > 0) {
            int now = (int) Math.min(100, loaded.values().stream().mapToLong(Long::longValue).sum() * 100 / size);
            if (now > highest) {
                highest = now;
                percent.accept(now);
            }
        }
    }
}
