package com.bundle.orbit.battle;

import com.bundle.orbit.game.GameRules;
import com.bundle.orbit.level.LevelPayload;
import java.time.Instant;
import java.util.List;

public record BattleView(
        String matchId,
        Instant createdAt,
        String status,
        int yourSeat,
        String opponentUsername,
        int turnSeat,
        int version,
        int turnsPlayed,
        Instant deadlineAt,
        Instant serverNow,
        List<Integer> scores,
        List<String> letters,
        List<GameRules.CellState> states,
        Board board,
        BattleRules.Award lastAward,
        Integer winnerSeat,
        boolean owlAvailable,
        boolean letterJokerAvailable,
        OwlHint owlHint,
        Instant yourReconnectDeadline,
        Instant opponentReconnectDeadline,
        Integer forfeitedSeat,
        String finishReason,
        boolean bonusTurn,
        List<BattleMatch.TurnEvent> turnHistory
) {
    public record OwlHint(int wordId, String clue) { }
    public record Board(int cols, int rows, List<LevelPayload.Cell> cells,
                        List<LevelPayload.Word> words) {
    }
}
