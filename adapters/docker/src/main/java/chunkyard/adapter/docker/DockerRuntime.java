package chunkyard.adapter.docker;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.command.CreateContainerCmd;
import com.github.dockerjava.api.command.InspectContainerResponse;
import com.github.dockerjava.api.exception.DockerException;
import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.api.exception.NotModifiedException;
import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.LogConfig;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientImpl;
import com.github.dockerjava.core.RemoteApiVersion;
import com.github.dockerjava.httpclient5.ApacheDockerHttpClient;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.ServerId;
import chunkyard.core.server.port.ServerRuntime;
import io.smallrye.common.annotation.Identifier;

/**
 * Runs every server in a container of its own. The container only sees the server's folder, has no more rights than
 * a normal program, and sits in its own network, away from Chunkyard's database and from the other servers.
 */
@ApplicationScoped
@Identifier("docker")
class DockerRuntime implements ServerRuntime {

    private static final String FOLDER = "/server";
    private static final long MEGABYTE = 1024 * 1024;
    /**
     * As good as none, because a server that is moved to the disk slows down the whole computer. Docker does not tell systemd
     * about a limit of zero, and systemd then lifts it with its next reload, such as after an update of the computer.
     */
    private static final long SWAP = MEGABYTE;
    private static final int MANY_CONNECTIONS = 200;
    private static final Duration PATIENCE = Duration.ofSeconds(10);
    /**
     * The system ends a program like this when it uses too much memory, and Docker does not always notice why. A
     * server that Chunkyard ended by force has the same code, but nobody asks why that one ended.
     */
    private static final long KILLED = 137;
    /** Docker Engine 26, the first that can mount a single folder of a volume. */
    private static final RemoteApiVersion OLDEST_API = RemoteApiVersion.create(1, 45);
    private static final Pattern PORT_TAKEN = Pattern.compile(
            "port is already allocated|address already in use|ports are not available", Pattern.CASE_INSENSITIVE);

    private final DockerSettings settings;
    private final FolderMounts mounts;
    private final DockerClient client;
    private volatile boolean suitable;

    @Inject
    DockerRuntime(@ConfigProperty(name = "chunkyard.data-dir", defaultValue = "/data") Path dataFolder,
            @ConfigProperty(name = "chunkyard.container", defaultValue = "false") boolean inContainer) {
        this(new DockerSettings(dataFolder, inContainer), Optional.empty());
    }

    /** @param address without one, Docker is looked for where its own command line tool looks */
    DockerRuntime(DockerSettings settings, Optional<URI> address) {
        this.settings = settings;
        this.mounts = new FolderMounts(settings);
        var config = DefaultDockerClientConfig.createDefaultConfigBuilder();
        address.ifPresent(uri -> config.withDockerHost(uri.toString()));
        var built = config.build();
        this.client = DockerClientImpl.getInstance(built, new ApacheDockerHttpClient.Builder()
                .dockerHost(built.getDockerHost())
                .sslConfig(built.getSSLConfig())
                // Reading a server's output keeps one connection busy for as long as the server runs.
                .maxConnections(MANY_CONNECTIONS)
                .connectionTimeout(Duration.ofSeconds(10))
                .build());
    }

    @Override
    public int memory() {
        return ask(docker -> (int) (docker.infoCmd().exec().getMemTotal() / MEGABYTE));
    }

    @Override
    public int cores() {
        return ask(docker -> docker.infoCmd().exec().getNCPU());
    }

    @Override
    public boolean isRunning(ServerId server) {
        return ask(docker -> inspect(docker, nameOf(server)).map(DockerRuntime::isRunning).orElse(false));
    }

    @Override
    public void start(Launch launch, IntConsumer progress) {
        ask(docker -> {
            String image = getReady(docker, launch, progress);
            removeIfThere(docker, nameOf(launch.server()));
            String container = create(docker, launch, image);
            try {
                docker.startContainerCmd(container).exec();
            } catch (RuntimeException e) {
                removeIfThere(docker, container);
                throw PORT_TAKEN.matcher(String.valueOf(e.getMessage())).find()
                        ? new ChunkyardException(ErrorCode.PORT_TAKEN, e)
                        : e;
            }
            return container;
        });
    }

    /** Returns the image with the right Java. */
    private static String getReady(DockerClient docker, Launch launch, IntConsumer progress) throws InterruptedException {
        String image = "eclipse-temurin:" + launch.java() + "-jre";
        pullIfMissing(docker, image, progress);
        createNetworkIfMissing(docker, nameOf(launch.server()));
        return image;
    }

    private String create(DockerClient docker, Launch launch, String image) throws IOException {
        ExposedPort minecraft = ExposedPort.tcp(Launch.MINECRAFT_PORT);
        CreateContainerCmd server = program(docker, launch, image, nameOf(launch.server()));
        server.getHostConfig().withPortBindings(new PortBinding(Ports.Binding.bindPort(launch.port()), minecraft));
        return server.withStdinOpen(true).withExposedPorts(minecraft).exec().getId();
    }

    /** Java in the server's folder, which can do nothing outside of it. */
    private CreateContainerCmd program(DockerClient docker, Launch launch, String image, String name) throws IOException {
        Path folder = settings.folderOf(launch.server());
        long memory = launch.memory() * MEGABYTE;
        return docker.createContainerCmd(image)
                .withName(name)
                .withLabels(Map.of("chunkyard.server", launch.server().toString()))
                .withEntrypoint("java")
                .withCmd(launch.arguments())
                .withWorkingDir(FOLDER)
                // The owner of the folder is whoever Chunkyard runs as, so both can always read each other's files.
                .withUser(Files.getAttribute(folder, "unix:uid") + ":" + Files.getAttribute(folder, "unix:gid"))
                .withHostConfig(HostConfig.newHostConfig()
                        .withMounts(List.of(mounts.mount(docker, folder, FOLDER)))
                        .withNetworkMode(nameOf(launch.server()))
                        .withMemory(memory)
                        .withMemorySwap(memory + SWAP)
                        .withPidsLimit(2048L)
                        .withCapDrop(Capability.ALL)
                        .withSecurityOpts(List.of("no-new-privileges"))
                        .withLogConfig(new LogConfig(LogConfig.LoggingType.JSON_FILE,
                                Map.of("max-size", "10m", "max-file", "3"))));
    }

    /** It gets a container of its own, which is gone afterwards. */
    @Override
    public RunEnd install(Launch launch, IntConsumer progress, Consumer<String> output) throws InterruptedException {
        String name = nameOf(launch.server()) + "-installer";
        ask(docker -> {
            String image = getReady(docker, launch, progress);
            removeByForce(docker, name);
            docker.startContainerCmd(program(docker, launch, image, name).exec().getId()).exec();
            return name;
        });
        RunEnd end = follow(name, (_, line) -> output.accept(line));
        ask(docker -> {
            removeByForce(docker, name);
            return name;
        });
        return end;
    }

    @Override
    public void stop(ServerId server, Duration patience) {
        ask(docker -> {
            try {
                return docker.stopContainerCmd(nameOf(server)).withTimeout((int) patience.toSeconds()).exec();
            } catch (NotModifiedException | NotFoundException e) {
                // It had ended already.
                return null;
            }
        });
    }

    @Override
    public void forget(ServerId server) {
        ask(docker -> {
            String name = nameOf(server);
            removeByForce(docker, name + "-installer");
            removeIfThere(docker, name);
            try {
                docker.removeNetworkCmd(name).exec();
            } catch (NotFoundException e) {
                // The server never ran.
            }
            return null;
        });
    }

    @Override
    public void type(ServerId server, String line) {
        ask(docker -> {
            var typed = new TypedLine(line);
            try (var _ = docker.attachContainerCmd(nameOf(server))
                    .withStdIn(typed)
                    .withFollowStream(true)
                    .exec(new ResultCallback.Adapter<Frame>())) {
                if (!typed.awaitSent()) {
                    throw new IOException("Docker did not take what was typed");
                }
            }
            return null;
        });
    }

    @Override
    public Connection connect(ServerId server, int port) {
        return ask(docker -> {
            String program = docker.execCreateCmd(nameOf(server))
                    .withAttachStdin(true)
                    .withAttachStdout(true)
                    .withCmd(PrivateConnection.command(port))
                    .exec().getId();
            PrivateConnection connection = new PrivateConnection();
            return docker.execStartCmd(program).withStdIn(connection.typed()).exec(connection);
        });
    }

    @Override
    public Usage usage(ServerId server) {
        return ask(docker -> {
            long mostMemory = docker.inspectContainerCmd(nameOf(server)).exec().getHostConfig().getMemory();
            String program = docker.execCreateCmd(nameOf(server))
                    .withAttachStdout(true)
                    .withCmd(ProgramStatistics.COMMAND)
                    .exec().getId();
            try (ProgramStatistics statistics = new ProgramStatistics()) {
                if (!docker.execStartCmd(program).exec(statistics).awaitCompletion(PATIENCE.toSeconds(), TimeUnit.SECONDS)) {
                    throw new IOException("Docker did not say in time what the server uses");
                }
                return statistics.usage(mostMemory);
            }
        });
    }

    @Override
    public RunEnd follow(ServerId server, BiConsumer<Instant, String> output) throws InterruptedException {
        return follow(nameOf(server), output);
    }

    private RunEnd follow(String container, BiConsumer<Instant, String> output) throws InterruptedException {
        Instant readUntil = Instant.EPOCH;
        while (true) {
            Optional<InspectContainerResponse> run = ask(docker -> inspect(docker, container));
            if (run.isEmpty()) {
                return RunEnd.FINISHED;
            }
            Optional<RunEnd> end = endOf(run.get());
            readUntil = readOutput(container, new Output(output, readUntil));
            if (end.isPresent()) {
                return end.get();
            }
            // Either the server has just ended, or the connection to Docker broke and the rest is still to come.
        }
    }

    private Instant readOutput(String container, Output output) throws InterruptedException {
        try {
            return ask(docker -> {
                try (output) {
                    docker.logContainerCmd(container)
                            .withStdOut(true)
                            .withStdErr(true)
                            .withTimestamps(true)
                            .withSince((int) output.last().getEpochSecond())
                            .withFollowStream(true)
                            .exec(output)
                            .awaitCompletion();
                }
                return output.last();
            });
        } catch (ChunkyardException e) {
            if (e.getCause() instanceof InterruptedException interrupted) {
                throw interrupted;
            }
            throw e;
        }
    }

    private static Optional<InspectContainerResponse> inspect(DockerClient docker, String container) {
        try {
            return Optional.of(docker.inspectContainerCmd(container).exec());
        } catch (NotFoundException e) {
            return Optional.empty();
        }
    }

    private static boolean isRunning(InspectContainerResponse container) {
        return Boolean.TRUE.equals(container.getState().getRunning());
    }

    /** Empty while it runs. */
    private static Optional<RunEnd> endOf(InspectContainerResponse container) {
        if (isRunning(container)) {
            return Optional.empty();
        }
        Long exitCode = container.getState().getExitCodeLong();
        if (Boolean.TRUE.equals(container.getState().getOOMKilled()) || Objects.equals(exitCode, KILLED)) {
            return Optional.of(RunEnd.OUT_OF_MEMORY);
        }
        return Optional.of(exitCode != null && exitCode == 0 ? RunEnd.FINISHED : RunEnd.FAILED);
    }

    /** An image that is there is never looked up again, so servers also start without the internet. */
    private static void pullIfMissing(DockerClient docker, String image, IntConsumer progress)
            throws InterruptedException {
        try {
            docker.inspectImageCmd(image).exec();
        } catch (NotFoundException missing) {
            PullProgress pull = new PullProgress(progress);
            try {
                docker.pullImageCmd(image).exec(pull).awaitCompletion();
            } catch (RuntimeException e) {
                throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED, e);
            }
            if (pull.problem() != null) {
                throw new ChunkyardException(ErrorCode.DOWNLOAD_FAILED, new IOException(pull.problem()));
            }
        }
    }

    private static void createNetworkIfMissing(DockerClient docker, String name) {
        try {
            docker.inspectNetworkCmd().withNetworkId(name).exec();
        } catch (NotFoundException missing) {
            docker.createNetworkCmd().withName(name).exec();
        }
    }

    /** Never by force: Docker refuses to remove a server that is still running, and that is right. */
    private static void removeIfThere(DockerClient docker, String container) {
        try {
            docker.removeContainerCmd(container).exec();
        } catch (NotFoundException e) {
            // Nothing to remove.
        }
    }

    /** Only for an installer, which has nothing to lose. */
    private static void removeByForce(DockerClient docker, String container) {
        try {
            docker.removeContainerCmd(container).withForce(true).exec();
        } catch (NotFoundException e) {
            // Nothing to remove.
        }
    }

    private static String nameOf(ServerId server) {
        return "chunkyard-" + server;
    }

    private <T> T ask(Question<T> question) {
        try {
            if (!suitable) {
                checkVersion();
                suitable = true;
            }
            return question.ask(client);
        } catch (ChunkyardException e) {
            throw e;
        } catch (DockerException e) {
            // Docker is there and has said no.
            throw new ChunkyardException(ErrorCode.RUNTIME_REFUSED, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ChunkyardException(ErrorCode.SERVERS_CANNOT_RUN, e);
        } catch (IOException | RuntimeException e) {
            throw new ChunkyardException(ErrorCode.SERVERS_CANNOT_RUN, e);
        }
    }

    private void checkVersion() {
        String version;
        try {
            version = client.versionCmd().exec().getApiVersion();
        } catch (DockerException e) {
            // Docker Desktop answers like this while Docker itself is not running.
            throw new ChunkyardException(ErrorCode.SERVERS_CANNOT_RUN, e);
        }
        if (!RemoteApiVersion.parseConfig(version).isGreaterOrEqual(OLDEST_API)) {
            throw new IllegalStateException("Chunkyard needs Docker Engine 26 or newer");
        }
    }

    @FunctionalInterface
    private interface Question<T> {
        T ask(DockerClient docker) throws IOException, InterruptedException;
    }
}
