package com.bundle.orbit.battle;

import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
@ConditionalOnProperty(name = "orbit.battle.enabled", havingValue = "true")
public class BattleSocketConfig implements WebSocketConfigurer {
    private final BattleSocketHandler handler;
    private final String[] allowedOrigins;

    public BattleSocketConfig(BattleSocketHandler handler,
            @Value("${ORBIT_ALLOWED_ORIGINS:http://localhost:5173,http://127.0.0.1:5173}")
            String origins) {
        this.handler = handler;
        this.allowedOrigins = Arrays.stream(origins.split(","))
                .map(String::trim).filter(origin -> !origin.isEmpty())
                .toArray(String[]::new);
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/api/battle/ws").setAllowedOrigins(allowedOrigins);
    }
}
