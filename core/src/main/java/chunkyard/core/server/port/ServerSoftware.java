package chunkyard.core.server.port;

import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import chunkyard.core.server.ServerKind;

/**
 * What makes Minecraft take plugins or mods. There is one for every kind of server except the normal game. Every method
 * can throw {@code SOFTWARE_UNREACHABLE}.
 */
public interface ServerSoftware {

    ServerKind kind();

    /** The versions of Minecraft that it has a finished build for. */
    Set<String> versions();

    /** The versions of Minecraft that only have builds which their makers do not call finished yet. */
    Set<String> unfinished();

    /** The newest finished build for a version of Minecraft. If there is none, it is the newest of the others. */
    Build newest(String version);

    /** A certain build, for somebody who already knows its name. It can also be an unfinished one. */
    Build build(String version, String name);

    InputStream download(Part part);

    /**
     * @param name      what its makers call it, such as 278 or 0.20.1
     * @param minecraft where it looks for Minecraft's own program in the server's folder
     * @param arguments what Java has to be told
     * @param installer what puts the parts together. Empty if the server can run as soon as all of them are there
     */
    record Build(String name, String minecraft, List<Part> parts, List<String> arguments, Optional<Installer> installer) {

        public Build {
            parts = List.copyOf(parts);
            arguments = List.copyOf(arguments);
        }

        public Build(String name, String minecraft, List<Part> parts, List<String> arguments) {
            this(name, minecraft, parts, arguments, Optional.empty());
        }
    }

    /**
     * A program that runs once in the server's folder, before the server itself does.
     *
     * @param part      the program, which nobody needs afterwards
     * @param arguments what Java has to be told to run it
     * @param sign      is in the line that it prints whenever it begins with another step
     * @param steps     how many of them there are
     * @param program   what Java has to be told afterwards to run the server
     * @param leftOvers what it leaves behind and nobody needs
     */
    record Installer(Part part, List<String> arguments, String sign, int steps, List<String> program,
            List<String> leftOvers) {

        public Installer {
            arguments = List.copyOf(arguments);
            program = List.copyOf(program);
            leftOvers = List.copyOf(leftOvers);
        }
    }

    /**
     * @param path     where it has to be in the server's folder
     * @param checksum SHA-1, SHA-256 or SHA-512
     * @param size     in bytes, or 0 if the source does not say
     */
    record Part(String path, String address, String checksum, long size) {
    }
}
