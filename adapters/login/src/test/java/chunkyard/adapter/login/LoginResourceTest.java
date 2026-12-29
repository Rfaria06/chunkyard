package chunkyard.adapter.login;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LoginResourceTest {

    @ParameterizedTest
    @ValueSource(strings = {"/", "/friends", "/servers/frostbite/players"})
    void leadsToPagesOfThisApp(String to) {
        assertThat(LoginResource.isPageOfThisApp(to)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "friends", "https://evil.example.com", "//evil.example.com", "/\\evil.example.com", "/%2fevil"})
    void leadsNowhereElse(String to) {
        assertThat(LoginResource.isPageOfThisApp(to)).isFalse();
    }
}
