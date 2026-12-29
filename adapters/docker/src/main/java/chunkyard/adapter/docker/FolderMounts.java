package chunkyard.adapter.docker;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.command.InspectContainerResponse;
import com.github.dockerjava.api.model.BindOptions;
import com.github.dockerjava.api.model.Mount;
import com.github.dockerjava.api.model.MountType;
import com.github.dockerjava.api.model.VolumeOptions;

/**
 * Gives a server its own folder and nothing else. Docker looks for folders on the computer, so when Chunkyard runs
 * in a container, this looks up which volume or folder of the computer its data really is in.
 */
final class FolderMounts {

    private static final Pattern OWN_ID = Pattern.compile("/containers/([0-9a-f]{64})/");

    private final DockerSettings settings;

    FolderMounts(DockerSettings settings) {
        this.settings = settings;
    }

    Mount mount(DockerClient docker, Path folder, String target) {
        Mount mount = new Mount().withTarget(target);
        if (!settings.inContainer()) {
            return bind(mount, folder.toAbsolutePath().toString());
        }
        InspectContainerResponse.Mount data = dataMount(docker.inspectContainerCmd(ownId()).exec().getMounts());
        String inside = Path.of(data.getDestination().getPath()).relativize(folder).toString();
        return data.getName() == null
                ? bind(mount, data.getSource() + "/" + inside)
                : mount.withType(MountType.VOLUME).withSource(data.getName()).withVolumeOptions(new OnlyFolder(inside));
    }

    private static Mount bind(Mount mount, String folder) {
        return mount.withType(MountType.BIND).withSource(folder).withBindOptions(new MissingOrNot());
    }

    private InspectContainerResponse.Mount dataMount(List<InspectContainerResponse.Mount> mounts) {
        return mounts.stream()
                .filter(mount -> settings.dataFolder().startsWith(mount.getDestination().getPath()))
                .max(Comparator.comparing(mount -> mount.getDestination().getPath().length()))
                .orElseThrow(() -> new IllegalStateException(
                        "Nothing is mounted at " + settings.dataFolder() + ", so the servers cannot reach their folders. "
                                + "Give Chunkyard's container a volume there, as compose.yaml does."));
    }

    /** Docker puts files such as /etc/hosts into every container, and their origin contains the container's id. */
    private static String ownId() {
        try {
            Matcher id = OWN_ID.matcher(Files.readString(Path.of("/proc/self/mountinfo")));
            return id.find() ? id.group(1) : Files.readString(Path.of("/etc/hostname")).strip();
        } catch (IOException e) {
            throw new IllegalStateException("Chunkyard cannot find out which container it runs in", e);
        }
    }

    /**
     * Docker Desktop remembers which folders were not there, and refuses one whose parent was deleted and made anew.
     * With this it does not ask its memory but tries to make the folder, and so finds the one that is there.
     */
    private static final class MissingOrNot extends BindOptions {

        private static final long serialVersionUID = 1L;

        @JsonProperty("CreateMountpoint")
        private final boolean createMountpoint = true;
    }

    /** Docker Engine 26 and newer can mount a single folder of a volume, but the library does not know that yet. */
    private static final class OnlyFolder extends VolumeOptions {

        private static final long serialVersionUID = 1L;

        @JsonProperty("Subpath")
        private final String subpath;

        OnlyFolder(String subpath) {
            this.subpath = subpath;
        }
    }
}
