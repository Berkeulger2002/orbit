package com.bundle.orbit.battle;

import com.bundle.orbit.game.GameRules;
import com.bundle.orbit.auth.GuestSessionDocument;
import com.bundle.orbit.auth.GuestSessionService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"orbit.battle.enabled=true", "ORBIT_ALLOW_GUESTS=true",
                "ORBIT_ALLOWED_ORIGINS=http://localhost:5173"})
class BattleTransportIntegrationTest {
    private static final String DATABASE = "orbit_battle_transport_"
            + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void mongo(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri", () ->
                "mongodb://127.0.0.1:27019/" + DATABASE
                        + "?replicaSet=rsOrbit&directConnection=true");
    }

    @Value("${local.server.port}") int port;
    @Autowired MongoTemplate mongo;
    @Autowired ObjectMapper json;
    @Autowired GuestSessionService guestSessions;

    private final HttpClient client = HttpClient.newHttpClient();

    @AfterEach
    void cleanIsolatedDatabase() {
        mongo.remove(new Query(), GuestSessionDocument.class);
        mongo.remove(new Query(), BattleInvite.class);
        mongo.remove(new Query(), BattleProfile.class);
        mongo.remove(new Query(), BattleMatch.class);
        mongo.remove(new Query(), BattlePlayerHistory.class);
    }

    @Test
    void jokerEndpointsKeepCluePrivateAndShareCorrectedBoard() throws Exception {
        String alice = guestSessions.create().token();
        String bob = guestSessions.create().token();
        request("POST", "/api/battle/search", alice, null);
        JsonNode started = request("POST", "/api/battle/search", bob, null).body();
        String matchId = started.path("matchId").asText();
        JsonNode aliceView = request("GET", "/api/battle/current", alice, null).body();
        Reply hint = request("POST", "/api/battle/" + matchId + "/owl", alice,
                "{\"wordId\":0,\"expectedVersion\":" + aliceView.path("version").asInt() + "}");
        assertEquals(200, hint.status());
        assertFalse(hint.body().path("owlHint").path("clue").asText().isBlank());
        assertEquals(409, request("POST", "/api/battle/" + matchId + "/owl", alice,
                "{\"wordId\":1,\"expectedVersion\":"
                        + hint.body().path("version").asInt() + "}").status());
        JsonNode bobView = request("GET", "/api/battle/current", bob, null).body();
        assertEquals(true, bobView.path("owlHint").isNull());
        assertEquals(true, bobView.path("owlAvailable").asBoolean());

        BattleMatch stored = mongo.findById(matchId, BattleMatch.class);
        String actor = bobView.path("turnSeat").asInt() == bobView.path("yourSeat").asInt()
                ? bob : alice;
        JsonNode actorView = actor.equals(bob) ? bobView : hint.body();
        int target = 0;
        while (stored.letters().get(target).equals(stored.level().solution().get(target))) target++;
        Reply corrected = request("POST", "/api/battle/" + matchId + "/letter-joker",
                actor, "{\"target\":" + target + ",\"expectedVersion\":"
                        + actorView.path("version").asInt() + "}");
        assertEquals(200, corrected.status());
        assertEquals(stored.level().solution().get(target),
                corrected.body().path("letters").get(target).asText());
        assertEquals(0, corrected.body().path("turnsPlayed").asInt());
        assertEquals(false, corrected.body().path("letterJokerAvailable").asBoolean());
        assertEquals(corrected.body().path("letters"),
                request("GET", "/api/battle/current", actor.equals(alice) ? bob : alice,
                        null).body().path("letters"));
    }

    @Test
    void browserCanSaveBattleUsernameWithOriginHeader() throws Exception {
        String token = guestSessions.create().token();
        HttpRequest preflight = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + "/api/battle/username"))
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "PUT")
                .header("Access-Control-Request-Headers", "authorization,content-type")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> preflightResponse = client.send(preflight,
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, preflightResponse.statusCode());
        assertEquals("http://localhost:5173", preflightResponse.headers()
                .firstValue("Access-Control-Allow-Origin").orElse(null));
        assertEquals(true, preflightResponse.headers()
                .firstValue("Access-Control-Allow-Methods").orElse("").contains("PUT"));

        HttpRequest save = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + "/api/battle/username"))
                .header("Origin", "http://localhost:5173")
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString("{\"username\":\"elma\"}"))
                .build();
        HttpResponse<String> saveResponse = client.send(save,
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, saveResponse.statusCode());
        assertEquals("http://localhost:5173", saveResponse.headers()
                .firstValue("Access-Control-Allow-Origin").orElse(null));
    }

    @Test
    void resignEndpointFinishesTheMatchForBothPlayers() throws Exception {
        String alice = guestSessions.create().token();
        String bob = guestSessions.create().token();
        String stranger = guestSessions.create().token();
        request("POST", "/api/battle/search", alice, null);
        JsonNode started = request("POST", "/api/battle/search", bob, null).body();
        String path = "/api/battle/" + started.path("matchId").asText() + "/resign";

        assertEquals(404, request("POST", path, stranger, null).status());
        Reply resigned = request("POST", path, alice, null);
        assertEquals(200, resigned.status());
        assertEquals("FINISHED", resigned.body().path("status").asText());
        assertEquals("RESIGNED", resigned.body().path("finishReason").asText());
        assertEquals(200, request("POST", path, alice, null).status());
        JsonNode forBob = request("GET", "/api/battle/current", bob, null).body();
        assertEquals("FINISHED", forBob.path("status").asText());
        assertEquals(forBob.path("yourSeat").asInt(), forBob.path("winnerSeat").asInt());
        assertEquals("WAITING", request("POST", "/api/battle/search", bob, null)
                .body().path("status").asText());
    }

    @Test
    void usernameInviteAndRematchReachBothSocketsWithANewPuzzle() throws Exception {
        String alice = request("POST", "/api/auth/guest", null, null)
                .body().path("token").asText();
        String bob = request("POST", "/api/auth/guest", null, null)
                .body().path("token").asText();
        SocketClient aliceSocket = connect(alice);
        SocketClient bobSocket = connect(bob);
        try {
            assertEquals("READY", json.readTree(aliceSocket.events().next()).path("type").asText());
            assertEquals("READY", json.readTree(bobSocket.events().next()).path("type").asText());
            assertEquals(200, request("PUT", "/api/battle/username", alice,
                    "{\"username\":\"alice\"}").status());
            assertEquals(200, request("PUT", "/api/battle/username", bob,
                    "{\"username\":\"bob\"}").status());

            Reply invite = request("POST", "/api/battle/invite", alice,
                    "{\"username\":\"bob\"}");
            String inviteId = invite.body().path("id").asText();
            assertEquals(200, invite.status());
            assertEquals("CHANGED", json.readTree(bobSocket.events().next()).path("type").asText());
            assertEquals("CHANGED", json.readTree(aliceSocket.events().next()).path("type").asText());
            assertEquals(inviteId, request("GET", "/api/battle/lobby", bob, null)
                    .body().path("incoming").get(0).path("id").asText());

            Reply accepted = request("POST", "/api/battle/invites/" + inviteId + "/accept",
                    bob, null);
            assertEquals(200, accepted.status());
            assertEquals("ACTIVE", accepted.body().path("status").asText());
            assertEquals("alice", accepted.body().path("opponentUsername").asText());
            assertEquals("CHANGED", json.readTree(bobSocket.events().next()).path("type").asText());
            assertEquals("CHANGED", json.readTree(aliceSocket.events().next()).path("type").asText());
            String firstId = accepted.body().path("matchId").asText();
            BattleMatch first = mongo.findById(firstId, BattleMatch.class);
            assertNotNull(first);
            mongo.updateFirst(Query.query(Criteria.where("_id").is(firstId)),
                    new Update().set("status", "FINISHED").set("open", false),
                    BattleMatch.class);

            Reply rematchRequest = request("POST", "/api/battle/" + firstId + "/rematch",
                    alice, null);
            assertEquals(200, rematchRequest.status());
            assertFalse(rematchRequest.body().path("invite").path("id").asText().isBlank());
            assertEquals("CHANGED", json.readTree(bobSocket.events().next()).path("type").asText());
            assertEquals("CHANGED", json.readTree(aliceSocket.events().next()).path("type").asText());

            Reply rematch = request("POST", "/api/battle/" + firstId + "/rematch",
                    bob, null);
            assertEquals(200, rematch.status());
            assertEquals("ACTIVE", rematch.body().path("match").path("status").asText());
            assertEquals("CHANGED", json.readTree(bobSocket.events().next()).path("type").asText());
            assertEquals("CHANGED", json.readTree(aliceSocket.events().next()).path("type").asText());
            String secondId = rematch.body().path("match").path("matchId").asText();
            BattleMatch second = mongo.findById(secondId, BattleMatch.class);
            assertNotNull(second);
            assertFalse(first.puzzleHash().equals(second.puzzleHash()));
            assertEquals(secondId, request("GET", "/api/battle/current", alice, null)
                    .body().path("matchId").asText());
        } finally {
            aliceSocket.socket().abort();
            bobSocket.socket().abort();
        }
    }

    @Test
    void twoIndependentClientsReceiveTheSameMatchMoveAndReconnect() throws Exception {
        String alice = request("POST", "/api/auth/guest", null, null)
                .body().path("token").asText();
        String bob = request("POST", "/api/auth/guest", null, null)
                .body().path("token").asText();
        assertFalse(alice.equals(bob));
        SocketClient aliceSocket = connect(alice);
        SocketClient bobSocket = connect(bob);
        try {
            assertEquals("READY", json.readTree(aliceSocket.events().next()).path("type").asText());
            assertEquals("READY", json.readTree(bobSocket.events().next()).path("type").asText());

            Reply waiting = request("POST", "/api/battle/search", alice, null);
            assertEquals(200, waiting.status());
            assertEquals("WAITING", waiting.body().path("status").asText());
            assertEquals("CHANGED", json.readTree(aliceSocket.events().next()).path("type").asText());

            Reply matched = request("POST", "/api/battle/search", bob, null);
            assertEquals(200, matched.status());
            assertEquals("ACTIVE", matched.body().path("status").asText());
            assertEquals("CHANGED", json.readTree(aliceSocket.events().next()).path("type").asText());
            assertEquals("CHANGED", json.readTree(bobSocket.events().next()).path("type").asText());

            JsonNode aliceView = request("GET", "/api/battle/current", alice, null).body();
            JsonNode bobView = request("GET", "/api/battle/current", bob, null).body();
            assertEquals(aliceView.path("matchId").asText(), bobView.path("matchId").asText());
            assertEquals(aliceView.path("letters"), bobView.path("letters"));
            assertEquals(aliceView.path("states"), bobView.path("states"));
            assertFalse(aliceView.path("serverNow").asText().isBlank());

            String matchId = aliceView.path("matchId").asText();
            BattleMatch match = mongo.findById(matchId, BattleMatch.class);
            assertNotNull(match);
            int[] swap = legalSwap(match);
            String actor = aliceView.path("turnSeat").asInt()
                    == aliceView.path("yourSeat").asInt() ? alice : bob;
            String move = "{\"moveId\":\"" + UUID.randomUUID() + "\",\"expectedVersion\":"
                    + aliceView.path("version").asInt() + ",\"from\":" + swap[0]
                    + ",\"to\":" + swap[1] + "}";
            Reply moved = request("POST", "/api/battle/" + matchId + "/move", actor, move);
            assertEquals(200, moved.status());
            assertEquals("CHANGED", json.readTree(aliceSocket.events().next()).path("type").asText());
            assertEquals("CHANGED", json.readTree(bobSocket.events().next()).path("type").asText());

            JsonNode aliceAfter = request("GET", "/api/battle/current", alice, null).body();
            JsonNode bobAfter = request("GET", "/api/battle/current", bob, null).body();
            assertEquals(aliceAfter.path("letters"), bobAfter.path("letters"));
            assertEquals(aliceAfter.path("scores"), bobAfter.path("scores"));
            assertEquals(aliceAfter.path("version"), bobAfter.path("version"));
            assertFalse(aliceView.path("letters").equals(aliceAfter.path("letters")));

            aliceSocket.socket().abort();
            JsonNode disconnected = null;
            for (int attempt = 0; attempt < 40; attempt++) {
                disconnected = request("GET", "/api/battle/current", bob, null).body();
                if (!disconnected.path("opponentReconnectDeadline").isNull()) break;
                Thread.sleep(50);
            }
            assertFalse(disconnected.path("opponentReconnectDeadline").isNull());
            SocketClient reconnected = connect(alice);
            try {
                String event = json.readTree(reconnected.events().next()).path("type").asText();
                if ("CHANGED".equals(event)) {
                    event = json.readTree(reconnected.events().next()).path("type").asText();
                }
                assertEquals("READY", event);
                JsonNode resumed = request("GET", "/api/battle/current", alice, null).body();
                assertEquals(matchId, resumed.path("matchId").asText());
                assertEquals(bobAfter.path("letters"), resumed.path("letters"));
                assertEquals(true, request("GET", "/api/battle/current", bob, null)
                        .body().path("opponentReconnectDeadline").isNull());
            } finally {
                reconnected.socket().abort();
            }
        } finally {
            aliceSocket.socket().abort();
            bobSocket.socket().abort();
        }
    }

    private Reply request(String method, String path, String token, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (body != null) builder.header("Content-Type", "application/json");
        HttpResponse<String> response = client.send(builder.build(),
                HttpResponse.BodyHandlers.ofString());
        return new Reply(response.statusCode(), json.readTree(response.body()));
    }

    private SocketClient connect(String token) {
        Events events = new Events();
        WebSocket socket = client.newWebSocketBuilder()
                .header("Origin", "http://localhost:5173")
                .buildAsync(URI.create("ws://127.0.0.1:" + port + "/api/battle/ws"), events)
                .join();
        socket.sendText("{\"type\":\"AUTH\",\"token\":\"" + token + "\"}", true).join();
        return new SocketClient(socket, events);
    }

    private int[] legalSwap(BattleMatch match) {
        for (int from = 0; from < match.letters().size(); from++) {
            for (int to = from + 1; to < match.letters().size(); to++) {
                if (GameRules.canSwap(match.level(), match.letters(), from, to)) {
                    return new int[] {from, to};
                }
            }
        }
        throw new AssertionError("Battle bölümünde takas bulunamadı.");
    }

    private record Reply(int status, JsonNode body) {
    }

    private record SocketClient(WebSocket socket, Events events) {
    }

    private static final class Events implements WebSocket.Listener {
        private final BlockingQueue<String> received = new LinkedBlockingQueue<>();
        private final StringBuilder partial = new StringBuilder();

        @Override
        public void onOpen(WebSocket socket) {
            socket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                received.add(partial.toString());
                partial.setLength(0);
            }
            socket.request(1);
            return null;
        }

        String next() throws InterruptedException {
            String event = received.poll(5, TimeUnit.SECONDS);
            assertNotNull(event, "WebSocket bildirimi gelmedi.");
            return event;
        }
    }
}
