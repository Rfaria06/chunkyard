package chunkyard.adapter.rest;

import java.util.Locale;
import java.util.ResourceBundle;

import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

/** What every failed request answers with: a code that never changes and a sentence to show as it is. */
@Schema(requiredProperties = {"code", "message"})
record ApiError(String code, String message) {

    private static final ResourceBundle SENTENCES = ResourceBundle.getBundle("chunkyard.adapter.rest.errors", Locale.ROOT);

    static Response response(int status, String code) {
        return Response.status(status)
                .type(MediaType.APPLICATION_JSON_TYPE)
                .entity(new ApiError(code, SENTENCES.getString(code)))
                .build();
    }
}
