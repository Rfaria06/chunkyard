package chunkyard.core.mod;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What becomes of the mods of a server with its next start.
 *
 * @param wishes   by the file that is there now, or by the new file if nothing is there yet. Empty means that it goes
 * @param software whether the programs that load the mods get their newest version as well
 * @param by       the name of the person who wanted something last
 * @param stopped  whether the server did not start with them. Then somebody has to say that they should be tried again
 */
record Changes(Map<String, Optional<Mod>> wishes, boolean software, Optional<String> by, boolean stopped) {

    static final Changes NONE = new Changes(Map.of(), false, Optional.empty(), false);

    boolean isEmpty() {
        return wishes.isEmpty() && !software;
    }

    /** What a server has after its next start. */
    List<Mod> madeTo(List<Mod> installed) {
        List<Mod> mods = new ArrayList<>();
        Map<String, Optional<Mod>> left = new LinkedHashMap<>(wishes);
        for (Mod mod : installed) {
            Optional<Mod> wish = left.containsKey(mod.file()) ? left.remove(mod.file()) : Optional.of(mod);
            wish.ifPresent(mods::add);
        }
        left.values().forEach(wish -> wish.ifPresent(mods::add));
        return mods;
    }

    /** Somebody wants something, so it is worth trying all of it again. */
    Changes with(String file, Optional<Mod> wish, List<Mod> installed) {
        Map<String, Optional<Mod>> more = new LinkedHashMap<>(wishes);
        Optional<Mod> now = installed.stream().filter(mod -> mod.file().equals(file)).findFirst();
        if (wish.equals(now)) {
            more.remove(file);
        } else {
            more.put(file, wish);
        }
        return new Changes(more, software, by, false);
    }

    Changes software(boolean software) {
        return new Changes(wishes, software, by, stopped);
    }

    Changes by(String name) {
        return new Changes(wishes, software, Optional.of(name), stopped);
    }

    Changes stopped(boolean stopped) {
        return new Changes(wishes, software, by, stopped);
    }

    /** Which file a mod has now, by the one that it has after its next start. */
    String fileBefore(String file) {
        return wishes.entrySet().stream()
                .filter(wish -> wish.getValue().filter(mod -> mod.file().equals(file)).isPresent())
                .map(Map.Entry::getKey)
                .findFirst().orElse(file);
    }

    /** Both together, where the later ones may be about files that only these changes have brought. */
    Changes then(Changes later) {
        Map<String, Optional<Mod>> both = new LinkedHashMap<>(wishes);
        later.wishes().forEach((file, wish) -> {
            String before = fileBefore(file);
            if (wish.isEmpty() && before.equals(file) && wishes.containsKey(file)) {
                both.remove(file);
            } else {
                both.put(before, wish);
            }
        });
        return new Changes(both, software || later.software(), later.by().or(() -> by), stopped);
    }
}
