package com.bundle.orbit.battle;

import com.bundle.orbit.game.GameRules;
import com.bundle.orbit.level.LevelPayload;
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
        String puzzleHash,
        String shapeHash,
        LevelPayload level,
        List<String> letters,
        List<Integer> scores,
        int turnSeat,
        int turnsPlayed,
        int version,
        Instant createdAt,
        Instant deadlineAt,
        String lastMoveId,
        List<String> usedMoveIds,
        BattleRules.Award lastAward,
        Integer winnerSeat,
        List<Integer> owlWordIds,
        List<Boolean> letterJokerUsed,
        List<String> clues,
        Instant disconnect0Until,
        Instant disconnect1Until,
        Integer forfeitedSeat,
        List<Integer> timeoutStreaks,
        String finishReason,
        Boolean bonusTurn,
        List<TurnEvent> turnHistory
) {
    public record TurnEvent(int turn, int seat, String kind, int points,
                            int letters, List<String> completedWords,
                            int speedBonus, Integer from, Integer to,
                            List<String> lettersAfter,
                            List<GameRules.CellState> statesAfter,
                            List<Integer> scoresAfter) { }
}
