package chunkyard.adapter.login;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.Path;

import io.quarkus.oidc.OidcSession;
import io.quarkus.security.identity.SecurityIdentity;

@Path("/api/v1/session")
class SessionResource {

    private final SecurityIdentity identity;
    private final OidcSession session;

    SessionResource(SecurityIdentity identity, OidcSession session) {
        this.identity = identity;
        this.session = session;
    }

    /** Signs out of Chunkyard only. The person stays signed in at the provider and everywhere else. */
    @DELETE
    public void signOut() {
        if (!identity.isAnonymous()) {
            session.logout().await().indefinitely();
        }
    }
}
