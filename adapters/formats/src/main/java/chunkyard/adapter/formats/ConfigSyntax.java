package chunkyard.adapter.formats;

import java.util.Locale;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;

import chunkyard.core.file.Mistake;
import chunkyard.core.file.port.SyntaxCheck;
import tools.jackson.core.JacksonException;
import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.toml.TomlMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** Reads config files the way the programs do that they are for. */
@ApplicationScoped
class ConfigSyntax implements SyntaxCheck {

    private final ObjectMapper strict = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    /** Many mods allow comments and more in their JSON, without a common name for that. */
    private final ObjectMapper relaxed = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(JsonReadFeature.ALLOW_JAVA_COMMENTS, JsonReadFeature.ALLOW_YAML_COMMENTS,
                    JsonReadFeature.ALLOW_SINGLE_QUOTES, JsonReadFeature.ALLOW_UNQUOTED_PROPERTY_NAMES,
                    JsonReadFeature.ALLOW_TRAILING_COMMA, JsonReadFeature.ALLOW_NON_NUMERIC_NUMBERS,
                    JsonReadFeature.ALLOW_LEADING_PLUS_SIGN_FOR_NUMBERS,
                    JsonReadFeature.ALLOW_LEADING_DECIMAL_POINT_FOR_NUMBERS,
                    JsonReadFeature.ALLOW_TRAILING_DECIMAL_POINT_FOR_NUMBERS)
            .build();
    private final ObjectMapper yaml = new YAMLMapper();
    private final ObjectMapper toml = new TomlMapper();

    @Override
    public Optional<Mistake> check(String name, String text, String before) {
        return switch (name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)) {
            case "json", "mcmeta" -> isFine(strict, before) ? check(strict, text) : compare(relaxed, text, before);
            case "json5", "jsonc" -> compare(relaxed, text, before);
            case "yml", "yaml" -> compare(yaml, text, before);
            case "toml" -> compare(toml, text, before);
            default -> Optional.empty();
        };
    }

    private static Optional<Mistake> compare(ObjectMapper format, String text, String before) {
        return isFine(format, before) ? check(format, text) : Optional.empty();
    }

    /** An empty file says nothing about its format, so it does not count as a special one. */
    private static boolean isFine(ObjectMapper format, String text) {
        return text.isBlank() || check(format, text).isEmpty();
    }

    private static Optional<Mistake> check(ObjectMapper format, String text) {
        try {
            format.readTree(text);
            return Optional.empty();
        } catch (JacksonException e) {
            int line = e.getLocation() == null ? 1 : Math.max(1, e.getLocation().getLineNr());
            return Optional.of(new Mistake(line, e.getOriginalMessage().lines().findFirst().orElse("").strip()));
        }
    }
}
