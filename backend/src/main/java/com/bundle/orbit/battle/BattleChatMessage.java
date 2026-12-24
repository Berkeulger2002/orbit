package com.bundle.orbit.battle;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("battle-chat-messages")
public record BattleChatMessage(
        @Id String id,
        String matchId,
        String userId,
        int seat,
        String messageId,
        String text,
        Instant createdAt
) { }
