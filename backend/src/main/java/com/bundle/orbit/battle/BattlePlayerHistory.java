package com.bundle.orbit.battle;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("battle-player-history")
public record BattlePlayerHistory(
        @Id String id,
        String userId,
        String puzzleHash,
        String shapeHash,
        String matchId,
        Instant firstSeenAt
) {
}
