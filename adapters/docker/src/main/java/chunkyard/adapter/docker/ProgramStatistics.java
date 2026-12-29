package chunkyard.adapter.docker;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.StreamType;

import chunkyard.core.server.port.ServerRuntime.Usage;

/**
 * Reads what Linux knows about the program in a container, as Docker itself only knows about the container as a whole. It
 * takes a few milliseconds, because the shell does all of it by itself and starts no other program.
 */
final class ProgramStatistics extends ResultCallback.Adapter<Frame> {

    /** The program is always the first one in its container. Threads can end while they are looked at. */
    private static final String READ = """
            read -r clock _ < /proc/uptime; echo "$clock"
            while read -r name size _; do [ "$name" = VmRSS: ] && echo "$size"; done < /proc/1/status
            read -r all < /proc/1/stat; echo "$all"
            for thread in /proc/1/task/*/stat; do read -r one < "$thread" && echo "$one"; done 2> /dev/null
            exit 0""";
    static final String[] COMMAND = {"bash", "-c", READ};

    private static final int KILOBYTE = 1024;
    /** Linux counts in hundredths of a second, whatever the computer. */
    private static final int MILLIS = 10;
    /** Where these two are, counted from behind the name. */
    private static final int IN_PROGRAM = 11;
    private static final int IN_SYSTEM = 12;

    private final ByteArrayOutputStream printed = new ByteArrayOutputStream();

    @Override
    public void onNext(Frame frame) {
        if (frame.getStreamType() == StreamType.STDOUT || frame.getStreamType() == StreamType.RAW) {
            printed.writeBytes(frame.getPayload());
        }
    }

    Usage usage(long mostMemory) throws IOException {
        List<String> lines = printed.toString(StandardCharsets.UTF_8).lines().toList();
        try {
            List<Usage.Thread> threads = new ArrayList<>();
            lines.stream().skip(3).forEach(line -> threads.add(thread(line)));
            return new Usage(Duration.ofMillis(Math.round(Double.parseDouble(lines.get(0)) * 1000)),
                    thread(lines.get(2)).processor(), threads, Long.parseLong(lines.get(1)) * KILOBYTE, mostMemory);
        } catch (IndexOutOfBoundsException | NumberFormatException e) {
            throw new IOException("The server has just ended, or its Linux is an unusual one", e);
        }
    }

    /** Such as {@code 69 (Server thread) S 0 1 1 0 -1 4194368 5 5239 0 1 104 10}, and more. Names can have spaces and brackets. */
    private static Usage.Thread thread(String line) {
        int name = line.indexOf('(');
        int rest = line.lastIndexOf(')');
        String[] numbers = line.substring(rest + 2).split(" ");
        return new Usage.Thread(Long.parseLong(line.substring(0, name - 1)), line.substring(name + 1, rest), Duration.ofMillis(
                (Long.parseLong(numbers[IN_PROGRAM]) + Long.parseLong(numbers[IN_SYSTEM])) * MILLIS));
    }
}
