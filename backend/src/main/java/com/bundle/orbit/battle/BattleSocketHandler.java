package com.bundle.orbit.battle;

import com.bundle.orbit.auth.GuestAuthorizationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.ObjectMapper;

@Component
@ConditionalOnProperty(name = "orbit.battle.enabled", havingValue = "true")
public class BattleSocketHandler extends TextWebSocketHandler {
    private final GuestAuthorizationService authorization;
    private final BattleEvents events;
    private final BattleService battle;
    private final ObjectMapper json;

    public BattleSocketHandler(GuestAuthorizationService authorization,
                               BattleEvents events, BattleService battle, ObjectMapper json) {
        this.authorization = authorization;
        this.events = events;
        this.battle = battle;
        this.json = json;
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        Object existingUser = session.getAttributes().get("userId");
        if (existingUser instanceof String userId) {
            try {
                var payload = json.readTree(message.getPayload());
                if ("emote.send".equals(payload.path("type").asText())) {
                    battle.sendEmote(
                            userId,
                            payload.path("matchId").asText(""),
                            payload.path("emoteId").asText(""));
                } else if ("chat.send".equals(payload.path("type").asText())) {
                    battle.sendChat(
                            userId,
                            payload.path("matchId").asText(""),
                            payload.path("messageId").asText(""));
                }
            } catch (RuntimeException ignored) {
                // Geçersiz tepki mesajı bağlantıyı düşürmez.
            }
            return;
        }
        try {
            var payload = json.readTree(message.getPayload());
            if (!"AUTH".equals(payload.path("type").asText())
                    || payload.path("token").asText().isBlank()) {
                session.close(CloseStatus.POLICY_VIOLATION);
                return;
            }
            String userId = authorization.requireUserId(
                    "Bearer " + payload.path("token").asText());
            session.getAttributes().put("userId", userId);
            events.subscribe(userId, session);
            synchronized (session) {
                session.sendMessage(new TextMessage("{\"type\":\"READY\"}"));
            }
            battle.reconnected(userId);
        } catch (RuntimeException exception) {
            session.close(CloseStatus.POLICY_VIOLATION);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Object userId = session.getAttributes().get("userId");
        if (userId instanceof String id && events.unsubscribe(id, session)) {
            battle.disconnected(id);
            if (events.isConnected(id)) battle.reconnected(id);
        }
    }
}
