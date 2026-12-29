package chunkyard.adapter.login;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.json.JsonString;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.jwt.JsonWebToken;

import chunkyard.core.account.Actor;
import chunkyard.core.account.ExternalIdentity;
import chunkyard.core.account.SignIn;
import io.quarkus.oidc.UserInfo;
import io.quarkus.oidc.runtime.OidcUtils;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.SecurityIdentityAugmentor;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;

/**
 * Hangs the core's {@link Actor} on every signed-in identity, as an attribute named after its class. Any
 * inbound adapter can read it from there without knowing how the person signed in.
 */
@ApplicationScoped
class ActorAugmentor implements SecurityIdentityAugmentor {

    private final SignIn signIn;
    private final String groupsClaim;

    ActorAugmentor(SignIn signIn,
            @ConfigProperty(name = "chunkyard.oidc.groups-claim", defaultValue = "groups") String groupsClaim) {
        this.signIn = signIn;
        this.groupsClaim = groupsClaim;
    }

    @Override
    public Uni<SecurityIdentity> augment(SecurityIdentity identity, AuthenticationRequestContext context) {
        if (!(identity.getPrincipal() instanceof JsonWebToken idToken)) {
            return Uni.createFrom().item(identity);
        }
        return context.runBlocking(() -> QuarkusSecurityIdentity.builder(identity)
                .addAttribute(Actor.class.getName(), signIn.recognise(describe(identity, idToken)))
                .build());
    }

    /** Some providers only name the person and their groups in the user info, so both places are read. */
    private ExternalIdentity describe(SecurityIdentity identity, JsonWebToken idToken) {
        UserInfo userInfo = identity.getAttribute(OidcUtils.USER_INFO_ATTRIBUTE);
        String name = Stream.<Function<String, String>>of(claim -> idToken.getClaim(claim), userInfo::getString)
                .flatMap(source -> Stream.of("preferred_username", "name", "email").map(source))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(idToken.getSubject());

        Set<String> groups = new HashSet<>(identity.getRoles());
        if (userInfo.contains(groupsClaim)) {
            userInfo.getArray(groupsClaim).getValuesAs(JsonString::getString).forEach(groups::add);
        }
        return new ExternalIdentity(idToken.getIssuer(), idToken.getSubject(), name, groups);
    }
}
