package com.bundle.orbit.battle;

import com.bundle.orbit.level.LevelPayload;
import java.util.List;

/** Server-authoritative scoring; the client never supplies points or a solution. */
public final class BattleRules {
    private BattleRules() {
    }

    public static Award score(LevelPayload level, List<String> before,
                              List<String> after, int seat, BattleSettings settings) {
        int letters = 0;
        for (int id = 0; id < after.size(); id++) {
            if (!before.get(id).equals(level.solution().get(id))
                    && after.get(id).equals(level.solution().get(id))) {
                letters++;
            }
        }
        int words = 0;
        for (LevelPayload.Word word : level.words()) {
            boolean wasComplete = word.cells().stream()
                    .allMatch(id -> before.get(id).equals(level.solution().get(id)));
            boolean isComplete = word.cells().stream()
                    .allMatch(id -> after.get(id).equals(level.solution().get(id)));
            if (!wasComplete && isComplete) {
                words++;
            }
        }
        return new Award(seat, letters * settings.letterPoints()
                + words * settings.wordBonus(),
                letters, words, false);
    }

    public static boolean solved(LevelPayload level, List<String> letters) {
        return letters.equals(level.solution());
    }

    public static int winner(List<Integer> scores) {
        return scores.get(0).equals(scores.get(1)) ? -1
                : scores.get(0) > scores.get(1) ? 0 : 1;
    }

    public record Award(int seat, int points, int letters, int words, boolean timeout) {
    }
}
