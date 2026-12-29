package chunkyard.adapter.rest;

import java.util.Locale;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import io.quarkus.security.AuthenticationCompletionException;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.UnauthorizedException;

class ErrorMappers {

    private static final Logger LOG = Logger.getLogger(ErrorMappers.class);

    @ServerExceptionMapper
    Response refused(ChunkyardException exception) {
        return ApiError.response(status(exception.code()), exception.code().name().toLowerCase(Locale.ROOT));
    }

    static int status(ErrorCode code) {
        return switch (code) {
            case ADMIN_ONLY -> 403;
        };
    }

    @ServerExceptionMapper({UnauthorizedException.class, AuthenticationFailedException.class,
            AuthenticationCompletionException.class})
    Response notSignedIn() {
        return ApiError.response(401, "not_signed_in");
    }

    /** Raised by Quarkus itself, for example for an address that does not exist or a body it cannot read. */
    @ServerExceptionMapper
    Response http(WebApplicationException exception) {
        int status = exception.getResponse().getStatus();
        if (status < 400) {
            return exception.getResponse();
        }
        if (status >= 500) {
            return unexpected(exception);
        }
        return ApiError.response(status, status == 404 ? "not_found" : "bad_request");
    }

    @ServerExceptionMapper
    Response unexpected(Exception exception) {
        LOG.error("A request failed", exception);
        return ApiError.response(500, "unexpected");
    }
}
