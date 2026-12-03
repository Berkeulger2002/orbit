package com.bundle.orbit.attempt.retry;

import java.time.Instant;
import java.util.List;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
public class ReplayRunRepository {
    private static final String RUNS = "runs";
    private final MongoTemplate mongo;

    public ReplayRunRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public Document findRun(String userId, String date, int puzzleId,
            int revision, int retryNumber) {
        return mongo.findOne(Query.query(Criteria.where("userId").is(userId)
                .and("date").is(date).and("puzzleId").is(puzzleId)
                .and("revision").is(revision)
                .and("retryNumber").is(retryNumber)), Document.class, RUNS);
    }

    public Document latest(String userId, String date, int puzzleId,
            int revision) {
        return mongo.findOne(Query.query(Criteria.where("userId").is(userId)
                        .and("date").is(date).and("puzzleId").is(puzzleId)
                        .and("revision").is(revision)
                        .and("retryNumber").gte(1))
                .with(Sort.by(Sort.Direction.DESC, "retryNumber")),
                Document.class, RUNS);
    }

    public void insert(Document run) {
        mongo.insert(run, RUNS);
    }

    public boolean extraMovesUsedElsewhere(String userId, String date,
            int puzzleId, int revision, int retryNumber) {
        return mongo.exists(Query.query(Criteria.where("userId").is(userId)
                .and("date").is(date).and("puzzleId").is(puzzleId)
                .and("revision").is(revision)
                .and("retryNumber").ne(retryNumber)
                .and("result.extraMoves").is(3)), RUNS);
    }

    public Document completeIfPlaying(String runId, String outcome,
            List<List<Integer>> swaps, int extraMoves, int movesLeft,
            long durationSec, Instant finishedAt) {
        Query playing = Query.query(Criteria.where("_id").is(runId)
                .and("result.status").is("PLAYING"));
        Update update = new Update()
                .set("result.status", outcome)
                .set("result.swaps", swaps)
                .set("result.extraMoves", extraMoves)
                .set("result.verified", true)
                .set("result.movesLeft", movesLeft)
                .set("result.durationSec", durationSec)
                .set("finishedAt", finishedAt);
        return mongo.findAndModify(playing, update,
                FindAndModifyOptions.options().returnNew(true),
                Document.class, RUNS);
    }

    public Document findById(String runId) {
        return mongo.findById(runId, Document.class, RUNS);
    }

    public long countRetries(String userId) {
        return mongo.count(Query.query(Criteria.where("userId").is(userId)
                .and("superseded").ne(true)
                .and("retryNumber").gte(1)), RUNS);
    }

    public long countCompleted(String userId) {
        return mongo.count(Query.query(Criteria.where("userId").is(userId)
                .and("superseded").ne(true)
                .and("retryNumber").gte(1)
                .and("result.status").in("SOLVED", "SOLVED_EXTRA", "LOST")),
                RUNS);
    }

    public long countSolved(String userId) {
        return mongo.count(Query.query(Criteria.where("userId").is(userId)
                .and("superseded").ne(true)
                .and("retryNumber").gte(1)
                .and("result.status").in("SOLVED", "SOLVED_EXTRA")), RUNS);
    }
}
