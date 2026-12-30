package chunkyard.adapter.mcstatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.OutsideView.Sight;
import tools.jackson.databind.ObjectMapper;

/** Answers are cut down from what mcstatus.io really sends. */
class StatusServiceTest {

    private static final Map<String, String> ANSWERS = Map.of(
            "/play.example.com:25565", """
                    {"online": true, "host": "play.example.com", "port": 25565, "ip_address": "203.0.113.7"}""",
            "/play.example.com:25566", """
                    {"online": false, "host": "play.example.com", "port": 25566, "ip_address": "203.0.113.7"}""",
            "/unknown.example.com:25565", """
                    {"online": false, "host": "unknown.example.com", "port": 25565, "ip_address": null}""");

    private HttpServer server;
    private StatusService service;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", request -> {
            byte[] answer = ANSWERS.getOrDefault(request.getRequestURI().getPath(), "").getBytes(StandardCharsets.UTF_8);
            request.sendResponseHeaders(answer.length == 0 ? 500 : 200, answer.length == 0 ? -1 : answer.length);
            request.getResponseBody().write(answer);
            request.close();
        });
        server.start();
        service = new StatusService(new ObjectMapper(), URI.create("http://localhost:" + server.getAddress().getPort() + "/"));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void saysWhetherAServerAnswersAndWhereItsNameLeads() {
        assertThat(service.look("play.example.com", 25565)).isEqualTo(new Sight(true, Optional.of("203.0.113.7")));
        assertThat(service.look("play.example.com", 25566)).isEqualTo(new Sight(false, Optional.of("203.0.113.7")));
        assertThat(service.look("unknown.example.com", 25565)).isEqualTo(new Sight(false, Optional.empty()));
    }

    @Test
    void saysSoIfTheServiceDoesNotAnswer() {
        assertThatExceptionOfType(ChunkyardException.class).isThrownBy(() -> service.look("broken.example.com", 1))
                .extracting(ChunkyardException::code).isEqualTo(ErrorCode.OUTSIDE_UNREACHABLE);
    }
}
