package chunkyard.core.mod;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.UseCase;
import chunkyard.core.account.Actor;
import chunkyard.core.activity.Activity.What;
import chunkyard.core.activity.Diary;
import chunkyard.core.mod.port.KeyCheck;
import chunkyard.core.mod.port.SourceKeys;

/** Connects Chunkyard with the places for mods and modpacks. Whoever has given a key never gets to see it again. */
@UseCase
public final class ManageSources {

    /** Anything else would not get through in a request. */
    private static final Pattern POSSIBLE_KEY = Pattern.compile("[!-~]{1,500}");

    private final SourceKeys keys;
    private final Diary diary;
    private final Map<Source, KeyCheck> checks = new EnumMap<>(Source.class);

    public ManageSources(SourceKeys keys, Collection<KeyCheck> checks, Diary diary) {
        this.keys = keys;
        this.diary = diary;
        checks.forEach(check -> this.checks.put(check.source(), check));
    }

    public List<SourceNow> all(Actor actor) {
        actor.requireAdmin();
        return Stream.of(Source.values()).map(this::now).toList();
    }

    private SourceNow now(Source source) {
        boolean needsKey = checks.containsKey(source);
        return new SourceNow(source, needsKey, !needsKey || keys.find(source).isPresent());
    }

    /**
     * @param needsKey  whether it only answers to somebody with a key
     * @param connected whether mods and modpacks can come from there
     */
    public record SourceNow(Source source, boolean needsKey, boolean connected) {
    }

    /** Tries the key out before it takes the place of the one that was there. */
    public SourceNow connect(Actor actor, Source source, String key) {
        actor.requireAdmin();
        String stripped = key.strip();
        if (!checks.containsKey(source) || !POSSIBLE_KEY.matcher(stripped).matches()) {
            throw new ChunkyardException(ErrorCode.SOURCE_KEY_WRONG);
        }
        checks.get(source).check(stripped);
        keys.save(source, stripped);
        diary.note(actor, What.SOURCE_CONNECTED, source.name(), "", "");
        return now(source);
    }

    /** What is installed from there stays, but without updates. */
    public SourceNow disconnect(Actor actor, Source source) {
        actor.requireAdmin();
        if (checks.containsKey(source)) {
            keys.delete(source);
            diary.note(actor, What.SOURCE_DISCONNECTED, source.name(), "", "");
        }
        return now(source);
    }
}
