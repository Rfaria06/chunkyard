package chunkyard.adapter.rest;

import java.util.Optional;

import jakarta.enterprise.context.RequestScoped;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.UriInfo;

import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Where friends reach the servers. Without a setting that is the name under which this request reached Chunkyard,
 * because the servers run on the same computer.
 */
@RequestScoped
class Addresses {

    /** Minecraft tries this one when an address names no port. */
    private static final int USUAL_PORT = 25565;

    private final String host;

    Addresses(@ConfigProperty(name = "chunkyard.friends-host") Optional<String> host, @Context UriInfo request) {
        this.host = host.orElseGet(() -> request.getBaseUri().getHost());
    }

    String host() {
        return host;
    }

    String forPort(int port) {
        return port == USUAL_PORT ? host : host + ":" + port;
    }
}
