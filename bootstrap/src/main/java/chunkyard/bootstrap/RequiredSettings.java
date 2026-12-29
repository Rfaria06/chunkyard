package chunkyard.bootstrap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Names what is missing before Quarkus starts, because its own message for that is a page of stack trace. */
final class RequiredSettings {

    private static final Map<String, String> REQUIRED = new LinkedHashMap<>();

    static {
        REQUIRED.put("CHUNKYARD_OIDC_ISSUER", "the address of your sign-in provider, such as https://auth.example.com");
        REQUIRED.put("CHUNKYARD_OIDC_CLIENT_ID", "the client id you gave Chunkyard at your sign-in provider");
        REQUIRED.put("CHUNKYARD_OIDC_CLIENT_SECRET", "the client secret that belongs to it");
    }

    private final Predicate<String> isSet;

    RequiredSettings(Predicate<String> isSet) {
        this.isSet = isSet;
    }

    static RequiredSettings fromThisContainer() {
        return new RequiredSettings(name -> {
            String value = System.getenv(name);
            return value != null && !value.isBlank() || Files.isReadable(Path.of("/run/secrets", name));
        });
    }

    String describeMissing() {
        String missing = REQUIRED.entrySet().stream()
                .filter(setting -> !isSet.test(setting.getKey()))
                .map(setting -> "  " + setting.getKey() + ": " + setting.getValue())
                .collect(Collectors.joining("\n"));
        if (missing.isEmpty()) {
            return "";
        }
        return """
                Chunkyard cannot start yet, because these settings are missing:

                %s

                Set each one as an environment variable, or as a secret file with that name in /run/secrets.
                A secret file has to be readable for every user, because Chunkyard does not run as root.
                """.formatted(missing);
    }
}
