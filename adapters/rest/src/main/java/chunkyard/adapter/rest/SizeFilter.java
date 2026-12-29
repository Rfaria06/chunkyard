package chunkyard.adapter.rest;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerRequestFilter;

/** A world can have any size, so Chunkyard accepts large requests. Everything else is read into the memory at once. */
class SizeFilter {

    private static final int MOST_BYTES = 1 << 20;

    @ServerRequestFilter
    Response refuseTooMuch(ContainerRequestContext request) {
        if ("application/zip".equals(request.getHeaderString(HttpHeaders.CONTENT_TYPE))) {
            return null;
        }
        boolean unknown = request.getHeaderString("Transfer-Encoding") != null;
        return unknown || request.getLength() > MOST_BYTES ? ApiError.response(413, "bad_request") : null;
    }
}
