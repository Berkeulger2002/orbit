package com.bundle.orbit.battle;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

@Component
@ConditionalOnProperty(name = "orbit.battle.enabled", havingValue = "true")
public class BattleEvents {
    private final ConcurrentHashMap<String, Set<WebSocketSession>> listeners =
            new ConcurrentHashMap<>();

    public void subscribe(String userId, WebSocketSession session) {
        listeners.computeIfAbsent(userId, ignored -> ConcurrentHashMap.newKeySet())
                .add(session);
    }

    public boolean unsubscribe(String userId, WebSocketSession session) {
        Set<WebSocketSession> sessions = listeners.get(userId);
        if (sessions != null) {
            sessions.remove(session);
            if (sessions.isEmpty()) {
                listeners.remove(userId, sessions);
                return true;
            }
        }
        return false;
    }

    public boolean isConnected(String userId) {
        Set<WebSocketSession> sessions = listeners.get(userId);
        return sessions != null && !sessions.isEmpty();
    }

    public void changed(List<String> players) {
        for (String player : players) {
            for (WebSocketSession session : listeners.getOrDefault(player, Set.of())) {
                try {
                    synchronized (session) {
                        if (session.isOpen()) {
                            session.sendMessage(new TextMessage("{\"type\":\"CHANGED\"}"));
                        }
                    }
                } catch (IOException exception) {
                    unsubscribe(player, session);
                }
            }
        }
    }
}
