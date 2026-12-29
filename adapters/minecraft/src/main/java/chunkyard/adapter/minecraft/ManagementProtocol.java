package chunkyard.adapter.minecraft;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import chunkyard.core.ChunkyardException;
import chunkyard.core.ErrorCode;
import chunkyard.core.server.port.ServerControl;
import chunkyard.core.server.port.ServerRuntime;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The server management protocol of Minecraft 1.21.9 and later, which is JSON-RPC over a WebSocket. Every change has a
 * connection of its own, because people change something so rarely.
 */
@ApplicationScoped
class ManagementProtocol implements ServerControl {

    private static final int ID = 1;

    private final ServerRuntime runtime;
    private final ObjectMapper json;

    ManagementProtocol(ServerRuntime runtime, ObjectMapper json) {
        this.runtime = runtime;
        this.json = json;
    }

    @Override
    public void change(Access server, String setting, Object value) {
        call(server, "minecraft:serversettings/" + setting + "/set", List.of(value));
    }

    @Override
    public void makeOperator(Access server, UUID player, String name, int level) {
        call(server, "minecraft:operators/add", List.of(List.of(Map.of(
                "player", player(player, name), "permissionLevel", level, "bypassesPlayerLimit", false))));
    }

    @Override
    public void removeOperator(Access server, UUID player, String name) {
        call(server, "minecraft:operators/remove", List.of(List.of(player(player, name))));
    }

    private static Map<String, String> player(UUID player, String name) {
        return Map.of("id", player.toString(), "name", name);
    }

    private void call(Access server, String method, List<?> params) {
        String request = json.writeValueAsString(
                Map.of("jsonrpc", "2.0", "id", ID, "method", method, "params", params));
        try (var connection = runtime.connect(server.server(), PORT);
                var socket = WebSocket.open(connection, server.secret())) {
            socket.send(request);
            JsonNode answer = json.readTree(socket.receive());
            // It also tells everyone what has changed, and not only whoever asked.
            while (answer.path("id").asInt(0) != ID) {
                answer = json.readTree(socket.receive());
            }
            if (answer.has("error")) {
                throw new IOException(method + " was refused: " + answer.get("error"));
            }
        } catch (IOException | JacksonException e) {
            throw new ChunkyardException(ErrorCode.SERVER_NOT_ANSWERING, e);
        }
    }
}
