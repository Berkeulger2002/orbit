package com.bundle.orbit.run.persistence;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

@Document("runs")
public record RunDocument(
        @Id String id,
        int schemaVersion,
        String langCode,

        String userId,
        String date,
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
        Instant finishedAt,
        Boolean superseded,
        Boolean archive
) {
    public RunDocument(
            String id, String userId, String date, int puzzleId, int revision,
            Status status, List<List<Integer>> swaps, int extraMoves, int movesLeft,
            long durationSec, Boolean verified, String platform, String appVersion,
            Instant startedAt, Instant finishedAt
    ) {
        this(id, userId, date, puzzleId, revision, status, swaps, extraMoves, movesLeft,
                durationSec, verified, platform, appVersion, startedAt, finishedAt, false);
    }

    public RunDocument(
            String id, String userId, String date, int puzzleId, int revision,
            Status status, List<List<Integer>> swaps, int extraMoves, int movesLeft,
            long durationSec, Boolean verified, String platform, String appVersion,
            Instant startedAt, Instant finishedAt, boolean archive
    ) {
        this(
                id == null ? key(userId, date, revision) : id,
                1, "tr", userId, date, puzzleId, revision, status, swaps,
                extraMoves, movesLeft, durationSec, verified,
                platform, appVersion, startedAt, finishedAt, false, archive
        );
    }

    public static String key(String userId, String date, int revision) {
        return userId + ":" + date + ":" + revision;
    }

    public enum Status {
        PLAYING,
        SOLVED,
        SOLVED_EXTRA,
        LOST
    }
}
