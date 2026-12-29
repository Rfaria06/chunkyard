package chunkyard.adapter.rest;

import java.net.URI;
import java.util.Set;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerRequestFilter;

/**
 * The browser adds the session cookie to every request, also to one that another website starts. Browsers say
 * where a request comes from, so a change is only accepted from Chunkyard's own pages. Scripts send neither
 * header and are not affected.
 */
class SameOriginFilter {

    private static final Set<String> READING = Set.of("GET", "HEAD", "OPTIONS");

    @ServerRequestFilter(preMatching = true)
    Response refuseForeignChanges(ContainerRequestContext request) {
        if (READING.contains(request.getMethod())) {
            return null;
        }
        String site = request.getHeaderString("Sec-Fetch-Site");
        boolean own;
        if (site != null) {
            own = site.equals("same-origin") || site.equals("none");
        } else {
            String origin = request.getHeaderString("Origin");
            own = origin == null || isSameHost(origin, request.getUriInfo().getRequestUri());
        }
        return own ? null : ApiError.response(403, "foreign_origin");
    }

    private static boolean isSameHost(String origin, URI request) {
        try {
            return request.getRawAuthority().equalsIgnoreCase(URI.create(origin).getRawAuthority());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
