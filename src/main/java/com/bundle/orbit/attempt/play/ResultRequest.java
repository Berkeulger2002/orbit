package com.bundle.orbit.attempt.play;

import java.util.List;

public record ResultRequest(
        String userId,
        String date,
        int puzzleId,
        int revision,
        List<List<Integer>> swaps,
        int extraMoves,
        Outcome outcome,
        long durationSec,
        String platform,
        String appVersion
) {

    public enum Outcome {
        SOLVED,
        SOLVED_EXTRA,
        LOST
    }
}