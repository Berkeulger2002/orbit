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
        String appVersion,
        String adProof
) {

    public ResultRequest(String userId, String date, int puzzleId, int revision,
            List<List<Integer>> swaps, int extraMoves, Outcome outcome,
            long durationSec, String platform, String appVersion) {
        this(userId, date, puzzleId, revision, swaps, extraMoves, outcome,
                durationSec, platform, appVersion, null);
    }

    public enum Outcome {
        SOLVED,
        SOLVED_EXTRA,
        LOST
    }
}
