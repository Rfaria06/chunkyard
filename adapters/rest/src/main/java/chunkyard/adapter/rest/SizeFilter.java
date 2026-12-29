package chunkyard.adapter.rest;

import java.util.Set;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerRequestFilter;

/** Files that people upload can have any size, so Chunkyard accepts large requests. All others are read at once. */
class SizeFilter {

    private static final int MOST_BYTES = 1 << 20;
    private static final Set<String> FILES = Set.of("application/zip", "application/java-archive",
            "application/octet-stream");

    @ServerRequestFilter
    Response refuseTooMuch(ContainerRequestContext request) {
        String type = request.getHeaderString(HttpHeaders.CONTENT_TYPE);
        if (type != null && FILES.contains(type)) {
            return null;
        }
        boolean unknown = request.getHeaderString("Transfer-Encoding") != null;
        return unknown || request.getLength() > MOST_BYTES ? ApiError.response(413, "bad_request") : null;
    }
}
