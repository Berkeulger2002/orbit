package com.bundle.orbit.attempt;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

@Document("player-runs")
public record AttemptDocument(
        @Id String id,
        int schemaVersion,
        String langCode,

        String userId,
        String date,
        int retryNumber,
        int puzzleId,
        int revision,

        @Field("result.status") Status status,
        @Field("result.swaps") List<List<Integer>> swaps,
        @Field("result.extraMoves") int extraMoves,
        @Field("result.movesLeft") int movesLeft,
        @Field("result.durationSec") long durationSec,
        @Field("result.verified") Boolean verified,

        String platform,
        String appVersion,
        Instant startedAt,
        Instant finishedAt
) {
    public AttemptDocument(String id, String userId, String date,
            int puzzleId, int revision, Status status, List<List<Integer>> swaps,
            int extraMoves, int movesLeft, long durationSec, Boolean verified,
            String platform, String appVersion, Instant startedAt, Instant finishedAt) {
        this(id == null ? userId + ":" + date + ":0" : id,
                1, "tr", userId, date, 0, puzzleId, revision, status, swaps,
                extraMoves, movesLeft, durationSec, verified,
                platform, appVersion, startedAt, finishedAt);
    }

    public enum Status {
        PLAYING,
        SOLVED,
        SOLVED_EXTRA,
        LOST
    }
}
