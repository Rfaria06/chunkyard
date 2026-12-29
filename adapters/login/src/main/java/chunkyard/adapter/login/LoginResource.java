package chunkyard.adapter.login;

import java.net.URI;

import jakarta.enterprise.event.Observes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;

import org.jboss.logging.Logger;

import chunkyard.core.account.Actor;
import io.quarkus.oidc.OIDCException;
import io.quarkus.security.AuthenticationCompletionException;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.ext.web.Router;

/**
 * The only page that starts a sign-in, and the only redirect address the provider has to know. Quarkus asks
 * for a login before the method below runs, so whoever gets there is signed in and is sent on.
 */
@Path("/login")
public class LoginResource {

    private static final Logger LOG = Logger.getLogger(LoginResource.class);

    private final SecurityIdentity identity;

    LoginResource(SecurityIdentity identity) {
        this.identity = identity;
    }

    @GET
    public Response signedIn(@QueryParam("to") String to) {
        Actor actor = identity.getAttribute(Actor.class.getName());
        LOG.infof("%s signed in %s", actor.name(), actor.admin() ? "as an admin" : "and is not in the admin group");
        return Response.seeOther(URI.create(isPageOfThisApp(to) ? to : "/")).build();
    }

    /** Anything else would let a crafted link send people to a foreign site right after they signed in. */
    static boolean isPageOfThisApp(String to) {
        return to != null && to.matches("/([A-Za-z0-9_~-][A-Za-z0-9._~/-]*)?");
    }

    /** The sign-in page explains what went wrong. Without this, people would see a bare server error. */
    void explainFailures(@Observes Router router) {
        router.route("/login").order(-1).failureHandler(login -> {
            switch (login.failure()) {
                case OIDCException unreachable -> {
                    LOG.error("The sign-in provider cannot be reached", unreachable);
                    login.redirect("/sign-in?error=provider_unavailable");
                }
                case AuthenticationCompletionException rejected -> {
                    LOG.error("A sign-in could not be finished", rejected);
                    login.redirect("/sign-in?error=not_finished");
                }
                // Among others the redirects that belong to every normal sign-in.
                case null, default -> login.next();
            }
        });
    }
}
