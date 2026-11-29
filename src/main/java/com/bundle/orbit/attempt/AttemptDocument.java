package com.bundle.orbit.attempt;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("attempts")
@CompoundIndex(
        name = "player_day_unique",
        def = "{'userId': 1, 'date': 1}",
        unique = true
)
public record AttemptDocument(
        @Id String id,

        String userId,
        String date,
        int puzzleId,
        int revision,

        Status status,
        List<List<Integer>> swaps,
        int extraMoves,
        int movesLeft,
        long durationSec,
        Boolean verified,

        String platform,
        String appVersion,
        Instant startedAt,
        Instant finishedAt
) {

    public enum Status {
        PLAYING,
        SOLVED,
        SOLVED_EXTRA,
        LOST
    }
}