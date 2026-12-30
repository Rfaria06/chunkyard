package chunkyard.adapter.docker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientImpl;
import com.github.dockerjava.httpclient5.ApacheDockerHttpClient;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerRuntime.Launch;
import chunkyard.core.server.port.ServerRuntime.RunEnd;
import chunkyard.core.server.port.ServerRuntime.Usage;

/** Runs the stand-in server in the Docker of this computer. */
class DockerRuntimeTest {

    private static final Duration PATIENCE = Duration.ofSeconds(60);

    private final DockerSettings settings = new DockerSettings(Path.of(System.getProperty("test-folder")), false);
    private final DockerRuntime runtime = new DockerRuntime(settings, Optional.empty());
    private final ServerId server = new ServerId(UUID.randomUUID());
    private final List<String> output = new CopyOnWriteArrayList<>();
    private int port;

    @BeforeEach
    void fillTheFolder() throws IOException {
        Files.createDirectories(settings.folderOf(server));
        Files.copy(Path.of(System.getProperty("stand-in-server")), settings.folderOf(server).resolve("server.jar"));
        try (ServerSocket free = new ServerSocket(0)) {
            port = free.getLocalPort();
        }
    }

    @AfterEach
    void cleanUp() throws IOException {
        var config = DefaultDockerClientConfig.createDefaultConfigBuilder().build();
        try (var docker = DockerClientImpl.getInstance(config,
                new ApacheDockerHttpClient.Builder().dockerHost(config.getDockerHost()).build())) {
            docker.removeContainerCmd("chunkyard-" + server).withForce(true).exec();
        } catch (NotFoundException e) {
            // This test started nothing.
        }
        try (var docker = DockerClientImpl.getInstance(config,
                new ApacheDockerHttpClient.Builder().dockerHost(config.getDockerHost()).build())) {
            docker.removeNetworkCmd("chunkyard-" + server).exec();
        } catch (NotFoundException e) {
            // Nor did it need a network.
        }
    }

    @Test
    void runsAServerFromStartToStop() throws Exception {
        runtime.start(launch(256), percent -> {
        });
        var end = follow(runtime, output);
        waitForOutput("Done (");
        assertThat(runtime.isRunning(server)).isTrue();
        new Socket("localhost", port).close();

        runtime.type(server, "say grüße");
        waitForOutput("[Server] grüße");
        runtime.type(server, "look");
        waitForOutput("User id: ");
        assertThat(output).anyMatch(line -> line.endsWith("Files here: logs server.jar world"));
        assertThat(output.getLast()).doesNotEndWith("User id: 0");

        runtime.stop(server, PATIENCE);
        end.get(60, TimeUnit.SECONDS);
        assertThat(output.getLast()).endsWith("All dimensions are saved");
        assertThat(settings.folderOf(server).resolve("saved")).exists();
        assertThat(runtime.isRunning(server)).isFalse();
        runtime.stop(server, PATIENCE);
    }

    @Test
    void reachesAPortThatIsOnlyOpenInsideOfTheServer() throws Exception {
        Files.writeString(settings.folderOf(server).resolve("server.properties"),
                "management-server-port=25585\nmanagement-server-secret=secret\n");
        runtime.start(launch(256), percent -> {
        });
        follow(runtime, output);
        waitForOutput("Done (");

        for (int time = 0; time < 2; time++) {
            try (var connection = runtime.connect(server, 25585)) {
                connection.out().write("GET / HTTP/1.1\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                assertThat(connection.in().readAllBytes()).asString(StandardCharsets.US_ASCII)
                        .isEqualTo("HTTP/1.1 401 Unauthorized\r\n\r\n");
            }
        }
        try (var connection = runtime.connect(server, 1)) {
            assertThat(connection.in().readAllBytes()).isEmpty();
        }
        runtime.stop(server, PATIENCE);
    }

    @Test
    void findsAServerAgainAndReplaysItsOutput() throws Exception {
        runtime.start(launch(256), percent -> {
        });
        follow(runtime, output);
        waitForOutput("Done (");

        var afterwards = new DockerRuntime(settings, Optional.empty());
        List<String> replayed = new CopyOnWriteArrayList<>();
        assertThat(afterwards.isRunning(server)).isTrue();
        var end = follow(afterwards, replayed);
        afterwards.type(server, "stop");

        assertThat(end.get(60, TimeUnit.SECONDS)).isEqualTo(RunEnd.FINISHED);
        assertThat(replayed).anyMatch(line -> line.contains("Done (")).anyMatch(line -> line.endsWith("Stopping the server"));

        List<String> later = new ArrayList<>();
        assertThat(runtime.follow(server, (at, line) -> later.add(line))).isEqualTo(RunEnd.FINISHED);
        assertThat(later).isEqualTo(replayed);
    }

    @Test
    void tellsHowAServerEnded() throws Exception {
        runtime.start(launch(256), percent -> {
        });
        var crash = follow(runtime, output);
        runtime.type(server, "crash");
        assertThat(crash.get(60, TimeUnit.SECONDS)).as("It said %s", output).isEqualTo(RunEnd.FAILED);

        runtime.start(launch(128, "-XX:MaxDirectMemorySize=1g"), percent -> {
        });
        var leak = follow(runtime, output);
        runtime.type(server, "leak");
        assertThat(leak.get(60, TimeUnit.SECONDS)).as("It said %s", output).isEqualTo(RunEnd.OUT_OF_MEMORY);
    }

    /** The test above failed now and then on Linux, whenever systemd was reloaded meanwhile. */
    @Test
    void aServerHasALimitForSwapThatSystemdKnows() throws IOException {
        runtime.start(launch(256), percent -> {
        });

        var config = DefaultDockerClientConfig.createDefaultConfigBuilder().build();
        try (var docker = DockerClientImpl.getInstance(config,
                new ApacheDockerHttpClient.Builder().dockerHost(config.getDockerHost()).build())) {
            var limits = docker.inspectContainerCmd("chunkyard-" + server).exec().getHostConfig();
            assertThat(limits.getMemorySwap() - limits.getMemory()).isBetween(1L, 1L << 20);
        }
    }

    @Test
    void runsAnInstallerInTheFolderOfTheServerUntilItEnds() throws Exception {
        for (int time = 0; time < 2; time++) {
            assertThat(runtime.install(new Launch(server, 25, 256, port, List.of("-version")), percent -> {
            }, output::add)).isEqualTo(RunEnd.FINISHED);
        }
        assertThat(output).anyMatch(line -> line.contains("25."));
        assertThat(runtime.install(new Launch(server, 25, 256, port, List.of("-jar", "missing.jar")), percent -> {
        }, output::add)).isEqualTo(RunEnd.FAILED);
        assertThat(runtime.isRunning(server)).isFalse();
    }

    @Test
    void forgetsAServerOnlyOnceItHasEnded() throws Exception {
        runtime.forget(server);
        runtime.start(launch(256), percent -> {
        });
        var end = follow(runtime, output);
        waitForOutput("Done (");
        assertProblem(ErrorCode.RUNTIME_REFUSED, () -> runtime.forget(server));

        runtime.type(server, "stop");
        assertThat(end.get()).isEqualTo(RunEnd.FINISHED);
        runtime.forget(server);

        output.clear();
        assertThat(runtime.follow(server, (_, line) -> output.add(line))).isEqualTo(RunEnd.FINISHED);
        assertThat(output).isEmpty();
    }

    @Test
    void noticesThatAnotherProgramHasThePort() throws IOException {
        try (ServerSocket _ = new ServerSocket(port)) {
            assertProblem(ErrorCode.PORT_TAKEN, () -> runtime.start(launch(256), percent -> {
            }));
        }
        assertThat(runtime.isRunning(server)).isFalse();
    }

    @Test
    void aServerThatNeverRanEndsAtOnce() throws InterruptedException {
        assertThat(runtime.follow(server, (at, line) -> output.add(line))).isEqualTo(RunEnd.FINISHED);
        assertThat(output).isEmpty();
    }

    /** Docker Desktop goes on saying that such a folder does not exist. */
    @Test
    void startsAServerAfterAllFoldersWereDeletedAndMadeAnew() throws Exception {
        var elsewhere = new DockerSettings(settings.dataFolder().resolve("anew-" + server), false);
        var runtime = new DockerRuntime(elsewhere, Optional.empty());
        for (int time = 0; time < 2; time++) {
            deleteAll(elsewhere.dataFolder());
            Files.createDirectories(elsewhere.folderOf(server));
            Files.copy(Path.of(System.getProperty("stand-in-server")), elsewhere.folderOf(server).resolve("server.jar"));

            output.clear();
            runtime.start(launch(256), percent -> {
            });
            var end = follow(runtime, output);
            waitForOutput("Done (");
            runtime.type(server, "stop");
            assertThat(end.get(60, TimeUnit.SECONDS)).isEqualTo(RunEnd.FINISHED);
            assertThat(elsewhere.folderOf(server).resolve("saved")).exists();
        }
    }

    @Test
    void saysSoWhenDockerRefuses() {
        int tooLittleForDocker = 1;

        assertProblem(ErrorCode.RUNTIME_REFUSED, () -> runtime.start(launch(tooLittleForDocker), percent -> {
        }));
    }

    @Test
    void saysSoWhenThereIsNoDocker() {
        var nowhere = new DockerRuntime(settings, Optional.of(URI.create("unix:///nowhere/docker.sock")));

        assertProblem(ErrorCode.SERVERS_CANNOT_RUN, nowhere::memory);
    }

    @Test
    void knowsTheComputer() {
        assertThat(runtime.memory()).isGreaterThan(1000);
        assertThat(runtime.cores()).isPositive();
    }

    @Test
    void saysHowBusyAServerIs() throws Exception {
        runtime.start(launch(256), percent -> {
        });
        follow(runtime, output);
        waitForOutput("Done (");
        Usage before = runtime.usage(server);
        runtime.type(server, "struggle");
        waitForOutput("Can't keep up!");
        Thread.sleep(500);
        Usage after = runtime.usage(server);
        runtime.stop(server, PATIENCE);

        assertThat(after.mostMemory()).isEqualTo(256 << 20);
        assertThat(after.memory()).isBetween(10L << 20, 256L << 20);
        Duration elapsed = after.clock().minus(before.clock());
        assertThat(elapsed).isBetween(Duration.ofMillis(500), PATIENCE);
        assertThat(after.processor().minus(before.processor())).isGreaterThan(Duration.ofMillis(300));
        assertThat(gameThread(after).processor().minus(gameThread(before).processor()))
                .isBetween(Duration.ofMillis(300), elapsed.plusMillis(20));
        assertProblem(ErrorCode.RUNTIME_REFUSED, () -> runtime.usage(server));
    }

    private static Usage.Thread gameThread(Usage usage) {
        return usage.threads().stream().filter(thread -> thread.name().equals("Server thread")).findFirst().orElseThrow();
    }

    private static void deleteAll(Path folder) throws IOException {
        if (Files.exists(folder)) {
            try (var files = Files.walk(folder)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(file);
                }
            }
        }
    }

    private Launch launch(int memory, String... extraArguments) {
        List<String> arguments = new ArrayList<>(List.of(extraArguments));
        arguments.addAll(List.of("-jar", "server.jar", "nogui"));
        return new Launch(server, 25, memory, port, arguments);
    }

    private CompletableFuture<RunEnd> follow(DockerRuntime runtime, List<String> output) {
        var end = new CompletableFuture<RunEnd>();
        Thread.startVirtualThread(() -> {
            try {
                end.complete(runtime.follow(server, (at, line) -> output.add(line)));
            } catch (InterruptedException | RuntimeException e) {
                end.completeExceptionally(e);
            }
        });
        return end;
    }

    private void waitForOutput(String text) throws InterruptedException {
        long deadline = System.nanoTime() + PATIENCE.toNanos();
        while (output.stream().noneMatch(line -> line.contains(text))) {
            assertThat(System.nanoTime()).as("Waited for \"%s\" in %s", text, output).isLessThan(deadline);
            Thread.sleep(20);
        }
    }

    private static void assertProblem(ErrorCode code, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(call)
                .extracting(ChunkyardException::code).isEqualTo(code);
    }
}
