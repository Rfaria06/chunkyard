package chunkyard.adapter.rest;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import io.quarkus.security.AuthenticationCompletionException;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.UnauthorizedException;
import tools.jackson.databind.exc.MismatchedInputException;

class ErrorMappers {

    private static final Logger LOG = Logger.getLogger(ErrorMappers.class);

    @ServerExceptionMapper
    Response refused(ChunkyardException exception) {
        int status = status(exception.code());
        if (status >= 500) {
            LOG.error("A request failed", exception);
        }
        return ApiError.response(status, ApiError.of(exception.code()));
    }

    static int status(ErrorCode code) {
        return switch (code) {
            case ADMIN_ONLY -> 403;
            case PERSON_NOT_FOUND, SERVER_NOT_FOUND, JOIN_LINK_UNKNOWN, BACKUP_NOT_FOUND, TASK_NOT_FOUND, PLAYER_UNKNOWN,
                    PLAYER_NOT_FOUND, SETTING_NOT_FOUND, WORLD_NOT_FOUND, MOD_NOT_FOUND, FILE_NOT_FOUND, IMPORT_NOT_FOUND,
                    UPGRADE_NOT_FOUND, MODPACK_NOT_FOUND -> 404;
            case SERVER_NAME_INVALID, LICENCE_NOT_ACCEPTED, VERSION_UNKNOWN, MEMORY_INVALID, COMMAND_INVALID,
                    BACKUP_NAME_INVALID, INTERVAL_INVALID, BAN_INVALID, SETTING_INVALID, WORLD_NAME_INVALID, WORLD_MISSING,
                    UPLOAD_BROKEN, IMPORT_EMPTY, MOD_FILE_WRONG, FILE_PATH_INVALID, MODPACK_FILE_WRONG, MOD_FILE_OTHER,
                    SOURCE_KEY_WRONG -> 400;
            case SERVER_BUSY, SERVER_NOT_ONLINE, PORT_TAKEN, SERVER_CRASHED, SERVER_OUT_OF_MEMORY, SERVER_NOT_SAVING,
                    JOB_RUNNING, BACKUP_DAMAGED, BACKUPS_DAMAGED, STOPPED_HALFWAY, SERVER_NOT_ANSWERING,
                    ROLE_NEEDS_STOP, PLAYERS_UNREADABLE, WORLD_IN_USE, WORLD_TOO_NEW, MODS_IMPOSSIBLE,
                    MOD_NOT_READY, MOD_ONLY_FOR_PLAYERS, MOD_CONFLICT, MOD_NEEDED, MODS_KEEP_IT_DOWN, FILE_NOT_EDITABLE,
                    FILE_CHANGED, UPGRADE_NOT_READY, UPGRADE_UNFINISHED, SOFTWARE_NOT_INSTALLED, MOD_PACKED,
                    MODPACK_FILES_MISSING, MODPACK_IMPOSSIBLE, MOD_BY_HAND, MOD_THERE_ALREADY, SOURCE_NOT_CONNECTED -> 409;
            case MINECRAFT_UNREACHABLE, OUTSIDE_UNREACHABLE, SOFTWARE_UNREACHABLE, MODS_UNREACHABLE, DOWNLOAD_FAILED, RUNTIME_REFUSED -> 502;
            case SERVERS_CANNOT_RUN, BACKUPS_UNREACHABLE -> 503;
            case DISK_FULL -> 507;
            case UNEXPECTED -> 500;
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

    /** Without this, Quarkus would answer with names from the Java code. */
    @ServerExceptionMapper
    Response unreadable(MismatchedInputException exception) {
        return ApiError.response(400, "bad_request");
    }

    @ServerExceptionMapper
    Response unexpected(Exception exception) {
        LOG.error("A request failed", exception);
        return ApiError.response(500, "unexpected");
    }
}
