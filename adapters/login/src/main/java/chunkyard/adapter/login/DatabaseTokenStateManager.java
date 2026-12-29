package chunkyard.adapter.login;

import java.time.Duration;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import io.quarkus.oidc.AuthorizationCodeTokens;
import io.quarkus.oidc.OidcRequestContext;
import io.quarkus.oidc.OidcTenantConfig;
import io.quarkus.oidc.TokenStateManager;
import io.quarkus.oidc.runtime.CodeAuthenticationMechanism;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;

/** Replaces the Quarkus default, which would put the tokens into the cookie. */
@Alternative
@Priority(1)
@ApplicationScoped
class DatabaseTokenStateManager implements TokenStateManager {

    /** The web app sends requests side by side, and some still carry the old cookie while another one renews it. */
    private static final Duration RENEWAL_OVERLAP = Duration.ofSeconds(30);

    /** Set by Quarkus while it swaps an expired session for a renewed one, and absent when someone signs out. */
    private static final String RENEWING = "refresh_token_grant_response";

    private final LoginSessions sessions;

    DatabaseTokenStateManager(LoginSessions sessions) {
        this.sessions = sessions;
    }

    @Override
    public Uni<String> createTokenState(RoutingContext routing, OidcTenantConfig config,
            AuthorizationCodeTokens tokens, OidcRequestContext<String> context) {
        long lifetime = routing.<Long>get(CodeAuthenticationMechanism.SESSION_MAX_AGE_PARAM);
        return context.runBlocking(() -> sessions.open(tokens, Duration.ofSeconds(lifetime)));
    }

    @Override
    public Uni<AuthorizationCodeTokens> getTokens(RoutingContext routing, OidcTenantConfig config, String id,
            OidcRequestContext<AuthorizationCodeTokens> context) {
        return context.runBlocking(() -> sessions.find(id).orElse(null));
    }

    @Override
    public Uni<Void> deleteTokens(RoutingContext routing, OidcTenantConfig config, String id,
            OidcRequestContext<Void> context) {
        boolean renewing = routing.get(RENEWING) != null;
        return context.runBlocking(() -> {
            if (renewing) {
                sessions.closeAfter(id, RENEWAL_OVERLAP);
            } else {
                sessions.close(id);
            }
            return null;
        });
    }
}
