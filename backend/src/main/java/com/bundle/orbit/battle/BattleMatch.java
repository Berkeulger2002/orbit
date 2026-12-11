package com.bundle.orbit.battle;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("battle-matches")
public record BattleMatch(
        @Id String id,
        List<String> players,
        String status,
        boolean open,
        List<String> letters,
        List<Integer> scores,
        int turnSeat,
        int turnsPlayed,
        int version,
        Instant createdAt,
        Instant deadlineAt,
        String lastMoveId,
        BattleRules.Award lastAward,
        Integer winnerSeat
) {
}
