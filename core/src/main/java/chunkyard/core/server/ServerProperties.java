package chunkyard.core.server;

import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import chunkyard.core.server.port.ServerControl;
import chunkyard.core.server.port.ServerControl.Access;
import chunkyard.core.server.port.ServerFolders;

/**
 * What Minecraft keeps in the file server.properties. A server only reads the file when it starts and writes it anew
 * from its memory whenever it likes, so changes are collected in a file next to it until the server starts again.
 */
public final class ServerProperties {

    static final String FILE = "server.properties";
    static final String CONTROL = "management-server-enabled";
    static final String CONTROL_SECRET = "management-server-secret";
    private static final String CHANGES = "chunkyard.properties";
    /** In front of a change that the running server does not follow yet. */
    private static final String WAITING = "waiting.";
    /** In front of a change that the running server follows, but would not write into its file. */
    private static final String FOLLOWED = "followed.";

    private final ServerFolders folders;
    private final PropertyFiles files;

    public ServerProperties(ServerFolders folders) {
        this.folders = folders;
        this.files = new PropertyFiles(folders);
    }

    /** As it is after the next start. Empty if nobody has set it, and the server does not know it either. */
    public synchronized Optional<String> get(ServerId server, String name) {
        Properties changes = files.read(server, CHANGES);
        return Optional.ofNullable(changes.getProperty(WAITING + name))
                .or(() -> Optional.ofNullable(changes.getProperty(FOLLOWED + name)))
                .or(() -> Optional.ofNullable(files.read(server, FILE).getProperty(name)))
                .map(String::strip);
    }

    /** Whether a change to it only counts after the next start. */
    public synchronized boolean isWaiting(ServerId server, String name) {
        return files.read(server, CHANGES).containsKey(WAITING + name);
    }

    /** Whether everyone who has the address can join. Chunkyard only lets people in who were added, unless told so. */
    public boolean isOpen(ServerId server) {
        return get(server, "white-list").filter("false"::equals).isPresent();
    }

    /** Changes them with the next start. */
    public synchronized void change(ServerId server, Map<String, String> values) {
        Properties now = files.read(server, FILE);
        Properties changes = files.read(server, CHANGES);
        values.forEach((name, value) -> {
            boolean followedAnother = changes.remove(FOLLOWED + name) != null;
            if (value.equals(now.getProperty(name)) && !followedAnother) {
                changes.remove(WAITING + name);
            } else {
                changes.setProperty(WAITING + name, value);
            }
        });
        files.write(server, CHANGES, changes);
    }

    /** The running server follows this already, but starts with what is in the file. */
    public synchronized void isFollowed(ServerId server, String name, String value) {
        Properties changes = files.read(server, CHANGES);
        changes.remove(WAITING + name);
        changes.setProperty(FOLLOWED + name, value);
        files.write(server, CHANGES, changes);
    }

    /** The running server follows this already and has written it into its file as well. */
    public synchronized void isWritten(ServerId server, String name) {
        Properties changes = files.read(server, CHANGES);
        if (changes.remove(WAITING + name) != null | changes.remove(FOLLOWED + name) != null) {
            files.write(server, CHANGES, changes);
        }
    }

    /** Empty if this version has no control, or if the server was started before Chunkyard knew about it. */
    public Optional<Access> control(Server server) {
        return Optional.of(server)
                .filter(ServerControl::isIn)
                .filter(known -> get(known.id(), CONTROL).filter("true"::equals).isPresent())
                .flatMap(known -> get(known.id(), CONTROL_SECRET))
                .map(secret -> new Access(server.id(), secret));
    }

    /**
     * Puts everything that was collected into the file. The server must not run.
     *
     * @param more what Chunkyard itself needs in there
     */
    synchronized void prepareStart(ServerId server, Map<String, String> more) {
        Properties settings = files.read(server, FILE);
        Properties changes = files.read(server, CHANGES);
        changes.stringPropertyNames().forEach(change ->
                settings.setProperty(change.replaceFirst("^(?:waiting|followed)\\.", ""), changes.getProperty(change)));
        more.forEach(settings::setProperty);
        files.write(server, FILE, settings);
        folders.delete(server, CHANGES);
    }
}
