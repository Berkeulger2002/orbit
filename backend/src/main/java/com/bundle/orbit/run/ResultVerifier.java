package com.bundle.orbit.run;

import com.bundle.orbit.game.GameRules;
import com.bundle.orbit.level.LevelPayload;
import java.util.ArrayList;
import java.util.List;

public final class ResultVerifier {

    private ResultVerifier() {
    }

    public static Verification verify(
            LevelPayload level,
            String date,
            int puzzleId,
            int revision,
            List<List<Integer>> swaps,
            int extraMoves,
            String outcome
    ) {
        if (level == null
                || swaps == null
                || outcome == null
                || puzzleId != level.puzzleId()
                || revision != level.revision()
                || !level.date().equals(date)) {
            return invalid();
        }

        if (extraMoves != 0 && extraMoves != 3) {
            return invalid();
        }

        int swapCount = swaps.size();
        if (swapCount > level.budget() + extraMoves) {
            return invalid();
        }

        if (extraMoves == 3 && swapCount <= level.budget()) {
            return invalid();
        }

        List<String> letters = new ArrayList<>(level.start());

        for (List<Integer> swap : swaps) {
            if (swap == null || swap.size() != 2) {
                return invalid();
            }

            Integer first = swap.get(0);
            Integer second = swap.get(1);

            if (first == null || second == null
                    || !GameRules.canSwap(level, letters, first, second)) {
                return invalid();
            }
            letters = GameRules.applySwap(letters, first, second);
        }

        boolean solved = letters.equals(level.solution());

        return switch (outcome) {
            case "SOLVED" -> (!solved || extraMoves != 0)
                    ? invalid()
                    : new Verification(true, level.budget() - swapCount);
            case "SOLVED_EXTRA" -> (!solved || extraMoves != 3)
                    ? invalid()
                    : new Verification(true, 0);
            case "LOST" -> (solved || swapCount != level.budget() + extraMoves)
                    ? invalid()
                    : new Verification(true, 0);
            default -> invalid();
        };
    }

    private static Verification invalid() {
        return new Verification(false, 0);
    }

    public record Verification(boolean verified, int movesLeft) {}
}
