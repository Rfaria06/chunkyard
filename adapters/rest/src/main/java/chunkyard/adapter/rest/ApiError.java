package chunkyard.adapter.rest;

import java.util.Locale;
import java.util.ResourceBundle;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

import chunkyard.core.ErrorCode;

/** What went wrong: a code that never changes and a sentence to show as it is. Every failed request answers with one. */
@Schema(requiredProperties = {"code", "message"})
record ApiError(String code, String message) {

    private static final ResourceBundle SENTENCES = ResourceBundle.getBundle("chunkyard.adapter.rest.errors", Locale.ROOT);

    static ApiError of(ErrorCode code) {
        return of(code.name().toLowerCase(Locale.ROOT));
    }

    private static ApiError of(String code) {
        return new ApiError(code, SENTENCES.getString(code));
    }

    static Response response(int status, String code) {
        return response(status, of(code));
    }

    static Response response(int status, ApiError error) {
        return Response.status(status)
                .type(MediaType.APPLICATION_JSON_TYPE)
                .entity(error)
                .build();
    }
}
