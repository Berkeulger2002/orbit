package com.bundle.orbit.attempt.play;

import com.bundle.orbit.level.LevelPayload;
import java.util.ArrayList;
import java.util.Collections;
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

            if (first == null
                    || second == null
                    || first.equals(second)
                    || first < 0
                    || second < 0
                    || first >= letters.size()
                    || second >= letters.size()) {
                return invalid();
            }

            boolean firstLocked = letters.get(first).equals(level.solution().get(first));
            boolean secondLocked = letters.get(second).equals(level.solution().get(second));

            if (firstLocked
                    || secondLocked
                    || letters.get(first).equals(letters.get(second))) {
                return invalid();
            }

            Collections.swap(letters, first, second);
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