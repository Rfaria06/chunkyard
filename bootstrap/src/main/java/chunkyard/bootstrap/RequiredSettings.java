package chunkyard.bootstrap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Names what is missing before Quarkus starts, because its own message for that is a page of stack trace. */
final class RequiredSettings {

    private static final Map<String, String> REQUIRED = new LinkedHashMap<>();
    private static final Map<String, String> REQUIRED_FOR_S3 = new LinkedHashMap<>();

    static {
        REQUIRED.put("CHUNKYARD_OIDC_ISSUER", "the address of your sign-in provider, such as https://auth.example.com");
        REQUIRED.put("CHUNKYARD_OIDC_CLIENT_ID", "the client id you gave Chunkyard at your sign-in provider");
        REQUIRED.put("CHUNKYARD_OIDC_CLIENT_SECRET", "the client secret that belongs to it");
        REQUIRED_FOR_S3.put("CHUNKYARD_S3_ACCESS_KEY", "the name of the key that may use your S3 storage");
        REQUIRED_FOR_S3.put("CHUNKYARD_S3_SECRET_KEY", "the secret part of that key");
    }

    private final Function<String, Optional<String>> settings;

    RequiredSettings(Function<String, Optional<String>> settings) {
        this.settings = settings;
    }

    static RequiredSettings fromThisContainer() {
        return new RequiredSettings(name -> {
            String value = System.getenv(name);
            return value != null && !value.isBlank() ? Optional.of(value) : fromSecret(name);
        });
    }

    private static Optional<String> fromSecret(String name) {
        try {
            return Optional.of(Files.readString(Path.of("/run/secrets", name)).strip());
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    String describeMissing() {
        boolean usesS3 = settings.apply("CHUNKYARD_BACKUPS").filter("s3"::equals).isPresent();
        String missing = Stream.of(REQUIRED, usesS3 ? REQUIRED_FOR_S3 : Map.<String, String>of())
                .flatMap(required -> required.entrySet().stream())
                .filter(setting -> settings.apply(setting.getKey()).isEmpty())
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
