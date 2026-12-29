package chunkyard.adapter.curseforge;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.mod.Source;
import chunkyard.core.mod.port.KeyCheck;
import chunkyard.core.mod.port.SourceKeys;
import chunkyard.internet.RemoteZip;
import chunkyard.internet.Web;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Asks CurseForge with the key of whoever runs Chunkyard. Its terms forbid to keep what it says, so nothing in here
 * remembers an answer. The key only goes to CurseForge itself, and stands in no message about what went wrong.
 */
@ApplicationScoped
class CurseForge implements KeyCheck {

    private static final URI SERVICE = URI.create("https://api.curseforge.com/v1/");
    private static final String FILES = ".forgecdn.net";
    private static final String KEY = "x-api-key";
    /** The number of Minecraft among the games of CurseForge. */
    static final int MINECRAFT = 432;
    /** The most that it answers at once. */
    static final int PAGE = 50;
    private static final int MOST_AT_ONCE = 200;
    /** Far more than any picture has. */
    private static final int MOST_BYTES = 1 << 20;
    private static final Pattern NUMBER = Pattern.compile("[1-9]\\d{0,11}");

    private final ObjectMapper json;
    private final URI service;
    private final Predicate<URI> isFile;
    private final Web web;

    @Inject
    CurseForge(ObjectMapper json, SourceKeys keys) {
        this(json, keys, SERVICE, address -> "https".equals(address.getScheme()) && address.getHost() != null
                && address.getHost().endsWith(FILES));
    }

    /** @param isFile whether CurseForge has its files at an address */
    CurseForge(ObjectMapper json, SourceKeys keys, URI service, Predicate<URI> isFile) {
        this.json = json;
        this.service = service;
        this.isFile = isFile;
        this.web = new Web(json, address -> secrets(address, keys.find(Source.CURSEFORGE)
                .orElseThrow(() -> new ChunkyardException(ErrorCode.SOURCE_NOT_CONNECTED))));
    }

    private Map<String, String> secrets(URI address, String key) {
        boolean isService = address.getScheme().equals(service.getScheme())
                && address.getAuthority().equals(service.getAuthority());
        return isService || isFile.test(address) ? Map.of(KEY, key) : Map.of();
    }

    @Override
    public Source source() {
        return Source.CURSEFORGE;
    }

    @Override
    public void check(String key) {
        Web candidate = new Web(json, address -> secrets(address, key));
        ask(() -> candidate.read(service.resolve("games/" + MINECRAFT)));
    }

    /** What it says about something. Empty if there is no such thing. */
    Optional<JsonNode> find(String question) {
        return ask(() -> web.findJson(service.resolve(question)).map(answer -> answer.path("data")));
    }

    List<JsonNode> list(String question) {
        return find(question).map(all -> all.valueStream().toList()).orElse(List.of());
    }

    /** Asks about many at once, by their numbers. What it does not know is missing in the answer. */
    List<JsonNode> all(String question, String name, Collection<Long> numbers) {
        List<Long> left = numbers.stream().distinct().toList();
        List<JsonNode> found = new ArrayList<>();
        for (int from = 0; from < left.size(); from += MOST_AT_ONCE) {
            List<Long> some = left.subList(from, Math.min(left.size(), from + MOST_AT_ONCE));
            found.addAll(ask(() -> web.ask(service.resolve(question), Map.of(name, some))).path("data").valueStream()
                    .toList());
        }
        return found;
    }

    /** Whoever makes a modpack must not decide freely what Chunkyard asks for in the network it runs in. */
    InputStream download(String address) {
        try {
            return web.get(fileAt(address));
        } catch (IOException e) {
            throw new ChunkyardException(isAboutKey(e) ? ErrorCode.SOURCE_KEY_WRONG : ErrorCode.DOWNLOAD_FAILED, e);
        }
    }

    RemoteZip zip(String address, long size) {
        return ask(() -> new RemoteZip(web, fileAt(address), size));
    }

    /** Always asks for it anew, like for everything else. Empty if the project has none. */
    Optional<byte[]> picture(long project) {
        String address = find("mods/" + project).map(mod -> mod.path("logo").path("thumbnailUrl").asString("")).orElse("");
        if (address.isEmpty()) {
            return Optional.empty();
        }
        return ask(() -> {
            try (InputStream picture = web.get(fileAt(address))) {
                return Optional.of(picture.readNBytes(MOST_BYTES));
            }
        });
    }

    private URI fileAt(String address) throws IOException {
        try {
            // Some names of files have characters in them that do not belong into an address.
            URI file = URI.create(address.replace(" ", "%20").replace("[", "%5B").replace("]", "%5D"));
            if (isFile.test(file)) {
                return file;
            }
        } catch (IllegalArgumentException e) {
            throw new IOException(e);
        }
        throw new IOException(address + " is no place for files of CurseForge");
    }

    /** Whatever goes wrong comes out as one of the problems that people can read about. */
    static <T> T ask(Question<T> question) {
        try {
            return question.ask();
        } catch (IOException e) {
            throw new ChunkyardException(isAboutKey(e) ? ErrorCode.SOURCE_KEY_WRONG : ErrorCode.MODS_UNREACHABLE, e);
        } catch (IllegalArgumentException | tools.jackson.core.JacksonException e) {
            throw new ChunkyardException(ErrorCode.MODS_UNREACHABLE, e);
        }
    }

    private static boolean isAboutKey(IOException problem) {
        return problem instanceof Web.Refused refused && (refused.status() == 401 || refused.status() == 403);
    }

    @FunctionalInterface
    interface Question<T> {
        T ask() throws IOException;
    }

    /** Everything at CurseForge has a number, and nothing else may become a part of an address. */
    static Optional<Long> number(String text) {
        return NUMBER.matcher(text).matches() ? Optional.of(Long.valueOf(text)) : Optional.empty();
    }
}
