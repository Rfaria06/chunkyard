package chunkyard.adapter.mcstatus;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.OutsideView;
import chunkyard.internet.Web;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** mcstatus.io, a free service that looks at Minecraft servers. It gets to know nothing but the address. */
@ApplicationScoped
class StatusService implements OutsideView {

    private static final URI SERVICE = URI.create("https://api.mcstatus.io/v2/status/java/");

    private final Web web;
    private final URI service;

    @Inject
    StatusService(ObjectMapper json) {
        this(json, SERVICE);
    }

    StatusService(ObjectMapper json, URI service) {
        this.web = new Web(json);
        this.service = service;
    }

    @Override
    public Sight look(String host, int port) {
        try {
            JsonNode answer = web.read(service.resolve(URLEncoder.encode(host + ":" + port, StandardCharsets.UTF_8)));
            return new Sight(answer.required("online").asBoolean(),
                    Optional.of(answer.path("ip_address").asString("")).filter(number -> !number.isEmpty()));
        } catch (IOException e) {
            throw new ChunkyardException(ErrorCode.OUTSIDE_UNREACHABLE, e);
        }
    }
}
