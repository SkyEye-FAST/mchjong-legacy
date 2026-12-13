package top.skyeyefast.mchjong.legacy;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.skyeyefast.mchjong.engine.*;

final class LegacyBotsTest {
    private static final String CATALOG = """
        {"protocol_version":1,"bots":[{"id":"test-4p","name":"Loopback","player_count":4,"presets":["TENHOU_4"]}]}
        """;

    @Test void wireChecksIdentityAndChoice() {
        var position = new BotPosition(1, "test-4p", RiichiPreset.TENHOU_4, UUID.randomUUID(), UUID.randomUUID(),
            4, 2, 4, 7, new BotPosition.Opening(0, 0, 0, 0, List.of(), List.of(), 12), List.of(),
            List.of(new RiichiAction(RiichiAction.Type.PASS)), null, null, List.of());
        var input = JsonParser.parseString(BotServiceClient.requestBody(position)).getAsJsonObject();
        assertEquals(1, input.get("protocol_version").getAsInt());
        assertEquals("PASS", input.getAsJsonArray("legal_actions").get(0).getAsJsonObject().get("type").getAsString());
        var reply = response(input);
        assertEquals(0, BotServiceClient.validatedIndex(position, reply.toString()));
        for (String field : reply.keySet()) {
            var missing = reply.deepCopy();
            missing.remove(field);
            assertThrows(IllegalStateException.class, () -> BotServiceClient.validatedIndex(position, missing.toString()));
        }
        for (String field : List.of("protocol_version", "seat", "hand_number", "decision", "action_index")) {
            var stale = reply.deepCopy();
            stale.addProperty(field, 99);
            assertThrows(IllegalStateException.class, () -> BotServiceClient.validatedIndex(position, stale.toString()));
        }
        assertThrows(IllegalStateException.class, () -> BotServiceClient.parseBots(CATALOG.replace("version\":1", "version\":2")));
    }

    @Test void requestDoesNotAcceptAnEndpointOrTrailingPayload() {
        var request = new BotAdvice.Request();
        request.window = 15;
        request.requestId = UUID.randomUUID();
        request.table = UUID.randomUUID();
        request.incarnation = UUID.randomUUID();
        request.decision = 120;
        request.bot = "test-4p";
        var buffer = Unpooled.buffer();
        try {
            request.toBytes(buffer);
            var decoded = new BotAdvice.Request();
            decoded.fromBytes(buffer);
            assertEquals(request.bot, decoded.bot);
            assertEquals(request.table, decoded.table);
            assertEquals(request.incarnation, decoded.incarnation);
            assertEquals(request.requestId, decoded.requestId);
            assertEquals(request.decision, decoded.decision);
            for (String invalid : List.of("", "http://127.0.0.1", "a".repeat(65), "test-4p\n")) {
                request.bot = invalid;
                request.toBytes(buffer.clear());
                assertThrows(IllegalArgumentException.class, () -> new BotAdvice.Request().fromBytes(buffer));
            }
        } finally {
            buffer.release();
        }
    }

    @Test void discoverySeatActionsAndOptInAdvice(@TempDir Path directory) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var posts = new AtomicInteger();
        server.createContext("/v1/bots", exchange -> send(exchange, CATALOG));
        server.createContext("/v1/decisions", exchange -> {
            var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            var request = JsonParser.parseString(body).getAsJsonObject();
            if (!exchange.getRequestMethod().equals("POST") || request.has("wall") || request.has("seats")
                    || request.getAsJsonObject("opening").getAsJsonArray("hand").size() != 13)
                throw new IOException("Unexpected position");
            for (var event : request.getAsJsonArray("events")) {
                var move = event.getAsJsonObject();
                if (move.get("kind").getAsString().equals("DRAW") && !move.get("seat").equals(request.get("seat"))
                        && move.has("tile") && !move.get("tile").isJsonNull()) throw new IOException("Private draw");
            }
            posts.incrementAndGet();
            send(exchange, response(request).toString());
        });
        server.start();
        try {
            UUID host = UUID.randomUUID();
            var room = new RiichiSession(UUID.randomUUID(), RiichiPreset.TENHOU_4, 83);
            room.configureWorld(WorldPolicy.DEFAULT);
            assertTrue(room.join(host, "Host", 0));
            var bots = new LegacyBots();
            BotServiceClient.load(directory);
            bots.prepare(room);
            assertTrue(room.externalBots().isEmpty());
            assertFalse(bots.state(room).adviceEnabled());
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort();
            var file = Files.createDirectories(directory.resolve("mchjong")).resolve("bot-service.json");
            Files.writeString(file, "{\"endpoint\":\"" + endpoint + "\",\"timeout_ms\":3000}");
            BotServiceClient.reload();
            await(() -> !BotServiceClient.availableBots().isEmpty());
            bots.prepare(room);
            assertEquals("disabled", BotServiceClient.adviceError("test-4p", room.rules()));
            assertEquals(0, posts.get());
            var choice = new RoomAction(RoomAction.Type.SET_BOT, List.of(1, BotDifficulty.values().length));
            var lobby = TableView.of(room, host, null, false, null, bots.state(room));
            assertEquals("Loopback", lobby.lobby().externalBots().getFirst().name());
            assertTrue(lobby.controls().stream().anyMatch(c -> c.name().equals("set_bot") && c.arguments().equals(choice.arguments())));
            assertFalse(new Gson().toJson(lobby).contains(endpoint));
            act(room, host, choice);
            var selected = TableView.of(room, host, null, false, null, bots.state(room));
            assertEquals("Loopback", selected.botName(selected.members().get(1)));
            Files.writeString(file, "{\"endpoint\":\"" + endpoint + "\",\"timeout_ms\":3000,\"advice\":true}");
            BotServiceClient.reload();
            await(() -> !BotServiceClient.availableBots().isEmpty());
            assertNull(BotServiceClient.adviceError("test-4p", room.rules()));
            assertEquals("unavailable", BotServiceClient.adviceError("other", room.rules()));
            assertEquals("unavailable", BotServiceClient.adviceError("test-4p", RiichiPreset.TENHOU_3.config()));

            for (int seat = 2; seat < 4; seat++)
                act(room, host, new RoomAction(RoomAction.Type.SET_BOT, List.of(seat, BotDifficulty.values().length)));
            act(room, host, new RoomAction(RoomAction.Type.BEGIN_SEATING));
            room.synchronizeSeats(Map.of(host, room.seatOf(host)));
            act(room, host, new RoomAction(RoomAction.Type.READY));
            for (int i = 0; i < 200 && (room.game() == null || !room.game().advicePositionReady()); i++) room.tick();
            assertNotNull(room.game());
            assertNull(room.game().advicePosition(UUID.randomUUID()));
            boolean human = false, external = false;
            for (int i = 0; i < 24 && (!human || !external); i++) {
                var game = room.game();
                var own = game.advicePosition(host);
                if (own != null) {
                    var issued = own.forBot("test-4p", own.sessionId());
                    var reply = BotServiceClient.requestDecision(issued).get(5, TimeUnit.SECONDS);
                    assertEquals(0, BotServiceClient.decisionIndex(issued, reply));
                    assertEquals(own.legalActions(), game.advicePosition(host).legalActions());
                    assertTrue(room.act(host, room.tableId(), room.incarnation(), own.decision(), 0));
                    human = true;
                } else {
                    long decision = game.decision();
                    await(() -> {
                        room.tick();
                        bots.tick(room);
                        return game.decision() != decision;
                    });
                    external = true;
                }
                room.tick();
            }
            assertTrue(human && external && posts.get() >= 2);
            BotServiceClient.stop();
            bots.prepare(room);
            assertTrue(room.externalBots().isEmpty());
            assertFalse(bots.state(room).adviceEnabled());
        } finally {
            BotServiceClient.stop();
            server.stop(0);
        }
    }

    private static void act(RiichiSession room, UUID host, RoomAction action) {
        int index = room.roomActions(host).indexOf(action);
        assertTrue(index >= 0 && room.actRoom(host, room.tableId(), room.incarnation(), room.decision(), index), action::toString);
    }

    private static void await(BooleanSupplier ready) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!ready.getAsBoolean()) {
            assertTrue(System.nanoTime() < deadline, "Loopback service did not respond in time");
            BotServiceClient.tick();
            Thread.sleep(5);
        }
    }

    private static JsonObject response(JsonObject request) {
        var reply = new JsonObject();
        for (String key : List.of("protocol_version", "bot_id", "table_id", "session_id", "hand_number", "seat", "decision"))
            reply.add(key, request.get(key));
        reply.addProperty("action_index", 0);
        return reply;
    }

    private static void send(HttpExchange exchange, String body) throws IOException {
        try (exchange) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}
