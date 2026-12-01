package com.bundle.orbit.attempt.play;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.bundle.orbit.level.LevelPayload;

public final class ResultVerifier {

    private ResultVerifier() {
    }

    public static Verification verify(
            LevelPayload level,
            ResultRequest request
    ) {
        if (level == null
                || request == null
                || request.swaps() == null
                || request.outcome() == null
                || request.puzzleId() != level.puzzleId()
                || request.revision() != level.revision()
                || !level.date().equals(request.date())) {
            return invalid();
        }

        int extraMoves = request.extraMoves();

        if (extraMoves != 0 && extraMoves != 3) {
            return invalid();
        }

        int swapCount = request.swaps().size();

        if (swapCount > level.budget() + extraMoves) {
            return invalid();
        }

        if (extraMoves == 3 && swapCount <= level.budget()) {
            return invalid();
        }

        List<String> letters = new ArrayList<>(level.start());

        for (List<Integer> swap : request.swaps()) {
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

            boolean firstLocked = letters.get(first)
                    .equals(level.solution().get(first));

            boolean secondLocked = letters.get(second)
                    .equals(level.solution().get(second));

            if (firstLocked
                    || secondLocked
                    || letters.get(first).equals(letters.get(second))) {
                return invalid();
            }

            Collections.swap(letters, first, second);
        }

        boolean solved = letters.equals(level.solution());

        return switch (request.outcome()) {
            case SOLVED -> {
                if (!solved || extraMoves != 0) {
                    yield invalid();
                }

                yield new Verification(
                        true,
                        level.budget() - swapCount
                );
            }

            case SOLVED_EXTRA -> {
                if (!solved || extraMoves != 3) {
                    yield invalid();
                }

                yield new Verification(true, 0);
            }

            case LOST -> {
                if (solved || swapCount != level.budget() + extraMoves) {
                    yield invalid();
                }

                yield new Verification(true, 0);
            }
        };
    }

    private static Verification invalid() {
        return new Verification(false, 0);
    }

    public record Verification(
            boolean verified,
            int movesLeft
    ) {
    }
}