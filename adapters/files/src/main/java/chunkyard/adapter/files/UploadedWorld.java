package chunkyard.adapter.files;

import java.util.Comparator;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;

/** Finds the world in whatever people zip: the world itself, a folder around it, or a whole server. */
final class UploadedWorld {

    private static final String LEVEL = "level.dat";

    private UploadedWorld() {
    }

    /** With a slash at the end, or empty if the zip is the world itself. The one that is the least deep wins. */
    static String folderIn(ZipFile zip) {
        try (Stream<? extends ZipEntry> entries = zip.stream()) {
            return entries.map(UploadedZip::nameOf)
                    .filter(name -> name.equals(LEVEL) || name.endsWith("/" + LEVEL))
                    .filter(UploadedWorld::isWorthKeeping)
                    .map(name -> name.substring(0, name.length() - LEVEL.length()))
                    .min(Comparator.<String>comparingLong(folder -> folder.chars().filter(c -> c == '/').count())
                            // Some servers keep the Nether and the End in folders of their own.
                            .thenComparing(folder -> folder.endsWith("_nether/") || folder.endsWith("_the_end/"))
                            .thenComparing(Comparator.naturalOrder()))
                    .orElseThrow(() -> new ChunkyardException(ErrorCode.WORLD_MISSING));
        }
    }

    /** macOS adds files of its own, and the lock belongs to the computer the world comes from. */
    static boolean isWorthKeeping(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        return !path.startsWith("__MACOSX/") && !name.startsWith("._") && !name.equals(".DS_Store")
                && !path.equals("session.lock");
    }
}
