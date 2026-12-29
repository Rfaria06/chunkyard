package chunkyard.adapter.fabric;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.Attributes.Name;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;

/**
 * The small program that starts Fabric, the same that Fabric's installer makes. It holds no code, but says where all
 * the code is.
 */
final class Launcher {

    static final String FILE = "fabric-server-launch.jar";
    /** Reads what stands in {@link #SETTINGS}, and expects Minecraft in server.jar. */
    private static final String MAIN = "net.fabricmc.loader.impl.launch.server.FabricServerLauncher";
    private static final String SETTINGS = "fabric-server-launch.properties";

    private Launcher() {
    }

    /** Always the same bytes for the same parts, so that it has a checksum like everything else. */
    static byte[] make(String mainClass, List<String> libraries) {
        Manifest manifest = new Manifest();
        Attributes attributes = manifest.getMainAttributes();
        attributes.put(Name.MANIFEST_VERSION, "1.0");
        attributes.put(Name.MAIN_CLASS, MAIN);
        attributes.put(Name.CLASS_PATH, String.join(" ", libraries));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream jar = new JarOutputStream(bytes)) {
            jar.putNextEntry(entry("META-INF/MANIFEST.MF"));
            manifest.write(jar);
            jar.putNextEntry(entry(SETTINGS));
            jar.write(("launch.mainClass=" + mainClass + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private static ZipEntry entry(String name) {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(0);
        return entry;
    }

    static String checksum(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
