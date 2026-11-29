package com.bundle.orbit.attempt;

import com.bundle.orbit.attempt.ResultVerifier.Verification;
import java.time.Instant;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

/** Compass için, kaynak oyun kayıtlarından yeniden kurulabilen deneme görünümü. */
@Service
public class PlayerRunProjection {
    private static final Logger log = LoggerFactory.getLogger(PlayerRunProjection.class);
    private static final String COLLECTION = "player-runs";
    private final MongoTemplate mongo;

    public PlayerRunProjection(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public void firstStarted(AttemptDocument attempt) {
        Update update = base(attempt.userId(), attempt.date(),
                attempt.puzzleId(), attempt.revision(), 0)
                .set("result.status", attempt.status().name())
                .set("startedAt", attempt.startedAt())
                .set("platform", attempt.platform())
                .set("appVersion", attempt.appVersion());
        write(attempt.userId(), attempt.date(), 0, update);
    }

    public void firstFinished(ResultRequest request, Verification verification,
                              AttemptDocument.Status status) {
        Update update = base(request.userId(), request.date(),
                request.puzzleId(), request.revision(), 0)
                .set("result.status", status.name())
                .set("result.verified", verification.verified())
                .set("result.movesLeft", verification.movesLeft())
                .set("result.durationSec", request.durationSec())
                .set("result.extraMoves", request.extraMoves())
                .set("result.swaps", request.swaps())
                .set("finishedAt", Instant.now())
                .set("platform", request.platform())
                .set("appVersion", request.appVersion());
        write(request.userId(), request.date(), 0, update);
    }

    public void retry(Document run) {
        String userId = run.getString("userId");
        String date = run.getString("date");
        Integer number = run.getInteger("retryNumber");
        if (userId == null || date == null || number == null) return;
        Update update = base(userId, date, run.getInteger("puzzleId", 0),
                run.getInteger("revision", 0), number)
                .set("result.status", run.getString("status"))
                .set("startedAt", run.get("startedAt"));
        copy(update, "result.verified", run, "verified");
        copy(update, "result.movesLeft", run, "movesLeft");
        copy(update, "result.durationSec", run, "durationSec");
        copy(update, "result.swaps", run, "swaps");
        copy(update, "finishedAt", run, "finishedAt");
        write(userId, date, number, update);
    }

    public void move(Document event) {
        int number = event.getInteger("retryNumber", 0);
        int index = event.getInteger("moveIndex", 0);
        if (index < 1 || index > 100) return;
        Update update = base(event.getString("userId"), event.getString("date"),
                event.getInteger("puzzleId", 0), 0, number)
                .set("movesByIndex." + index,
                        new Document("elapsedMs", event.get("elapsedMs"))
                                .append("occurredAt", event.get("occurredAt")));
        write(event.getString("userId"), event.getString("date"), number, update);
    }

    public void completedWords(Document event) {
        int number = event.getInteger("retryNumber", 0);
        int index = event.getInteger("moveIndex", 0);
        if (index < 1 || index > 100) return;
        Update update = base(event.getString("userId"), event.getString("date"),
                event.getInteger("puzzleId", 0), event.getInteger("revision", 0), number)
                .set("wordsByMove." + index,
                        new Document("wordIds", event.get("wordIds"))
                                .append("occurredAt", event.get("occurredAt")));
        write(event.getString("userId"), event.getString("date"), number, update);
    }

    public void rating(Document score) {
        int number = score.getInteger("retryNumber", 0);
        Update update = base(score.getString("userId"), score.getString("date"),
                score.getInteger("puzzleId", 0), 0, number)
                .set("rating.excitement", score.get("excitement"))
                .set("rating.difficulty", score.get("difficulty"))
                .set("rating.updatedAt", score.get("updatedAt"));
        write(score.getString("userId"), score.getString("date"), number, update);
    }

    private Update base(String userId, String date, int puzzleId,
                        int revision, int retryNumber) {
        Update update = new Update()
                .setOnInsert("schemaVersion", 1)
                .setOnInsert("langCode", "tr")
                .setOnInsert("userId", userId)
                .setOnInsert("date", date)
                .setOnInsert("retryNumber", retryNumber);
        if (puzzleId > 0) update.set("puzzleId", puzzleId);
        if (revision > 0) update.set("revision", revision);
        return update;
    }

    private void write(String userId, String date, int retryNumber, Update update) {
        if (userId == null || date == null) return;
        String id = userId + ":" + date + ":" + retryNumber;
        try {
            mongo.upsert(Query.query(Criteria.where("_id").is(id)),
                    update, COLLECTION);
        } catch (RuntimeException failure) {
            // Görünüm tekrar oluşturulabilir; oyun sonucunun kaydını engelleme.
            log.warn("Oyun görünümü güncellenemedi: {}", id, failure);
        }
    }

    private static void copy(Update update, String target, Document source, String field) {
        if (source.containsKey(field)) update.set(target, source.get(field));
    }
}
