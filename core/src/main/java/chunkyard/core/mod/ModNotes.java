package chunkyard.core.mod;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import chunkyard.core.mod.Release.Jar;

/** Writes mods into a properties file and reads them again. Every line about the same one starts the same way. */
final class ModNotes {

    private static final String SEPARATOR = " ";

    private final Properties notes;

    ModNotes(Properties notes) {
        this.notes = notes;
    }

    void write(String start, Mod mod) {
        put(start + "file", mod.file());
        put(start + "name", mod.name());
        put(start + "number", mod.number());
        put(start + "friends", mod.friends().name());
        put(start + "on", String.valueOf(mod.on()));
        put(start + "outdated", String.valueOf(mod.outdated()));
        put(start + "chosen", String.valueOf(mod.chosen()));
        put(start + "packed", String.valueOf(mod.packed()));
        put(start + "sha1", mod.sha1());
        put(start + "size", String.valueOf(mod.size()));
        put(start + "modified", mod.modified().toString());
        mod.release().ifPresent(release -> {
            if (release.source() == Source.MODRINTH) {
                write(start + "release.", release);
            } else {
                note(start + "release.", release);
            }
        });
    }

    /** CurseForge allows no more than that. Everything else is in the file of the mod. */
    private void note(String start, Release release) {
        put(start + "project", release.project());
        put(start + "id", release.id());
        put(start + "needs", String.join(SEPARATOR, release.needs()));
        put(start + "by-hand", String.valueOf(release.isByHand()));
    }

    Optional<Mod> readMod(String start) {
        if (get(start + "file") == null) {
            return Optional.empty();
        }
        Mod mod = new Mod(get(start + "file"), get(start + "name"), get(start + "number"),
                Friends.valueOf(get(start + "friends")), Boolean.parseBoolean(get(start + "on")),
                Boolean.parseBoolean(get(start + "outdated")), Boolean.parseBoolean(get(start + "chosen")),
                Boolean.parseBoolean(get(start + "packed")), get(start + "sha1"), Long.parseLong(get(start + "size")),
                Instant.parse(get(start + "modified")), Optional.empty());
        String project = get(start + "release.project");
        if (project == null) {
            return Optional.of(mod);
        }
        return Optional.of(mod.known(Source.of(project) == Source.MODRINTH
                ? readRelease(start + "release.").orElseThrow()
                : Release.noted(project, get(start + "release.id"), list(start + "release.needs"),
                        Boolean.parseBoolean(get(start + "release.by-hand")), mod)));
    }

    void write(String start, Release release) {
        put(start + "project", release.project());
        put(start + "id", release.id());
        put(start + "name", release.name());
        put(start + "number", release.number());
        put(start + "maturity", release.maturity().name());
        put(start + "published", release.published().toString());
        put(start + "friends", release.friends().name());
        put(start + "needs", String.join(SEPARATOR, release.needs()));
        put(start + "conflicts", String.join(SEPARATOR, release.conflicts()));
        put(start + "page", release.page());
        put(start + "jar", release.jar().name());
        put(start + "address", release.jar().address());
        put(start + "sha1", release.jar().sha1());
        put(start + "sha512", release.jar().sha512());
        put(start + "size", String.valueOf(release.jar().size()));
    }

    Optional<Release> readRelease(String start) {
        if (get(start + "id") == null) {
            return Optional.empty();
        }
        return Optional.of(new Release(get(start + "project"), get(start + "id"), get(start + "name"),
                get(start + "number"), Maturity.valueOf(get(start + "maturity")),
                Instant.parse(get(start + "published")), Friends.valueOf(get(start + "friends")),
                list(start + "needs"), list(start + "conflicts"), link(get(start + "page")),
                new Jar(get(start + "jar"), get(start + "address"), get(start + "sha1"), get(start + "sha512"),
                        Long.parseLong(get(start + "size")))));
    }

    /** A mod can write into the folder of its server, but must not lead people anywhere it likes. */
    static String link(String page) {
        return page.startsWith("https://") ? page : "";
    }

    private List<String> list(String name) {
        return Optional.ofNullable(get(name)).filter(text -> !text.isEmpty())
                .map(text -> List.of(text.split(SEPARATOR)))
                .orElse(List.of());
    }

    private String get(String name) {
        return notes.getProperty(name);
    }

    private void put(String name, String value) {
        notes.setProperty(name, value);
    }
}
