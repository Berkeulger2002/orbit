package com.bundle.orbit.attempt.persistence;

import java.util.List;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Bir oyuncunun oyun ve değerlendirme olaylarını birlikte gösteren kayıt. */
@Service
public class PlayerRunProjection {
    private static final String COLLECTION = "player-runs";
    private final MongoTemplate mongo;

    public PlayerRunProjection(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public void move(Document event) {
        int number = event.getInteger("retryNumber", 0);
        int index = event.getInteger("moveIndex", 0);
        if (index < 1 || index > 100) return;
        orderedEvent(event, "moves", "movesByIndex", "index",
                new Document("index", index)
                        .append("elapsedMs", event.get("elapsedMs"))
                        .append("occurredAt", event.get("occurredAt")));
    }

    public void completedWords(Document event) {
        int number = event.getInteger("retryNumber", 0);
        int index = event.getInteger("moveIndex", 0);
        if (index < 1 || index > 100) return;
        orderedEvent(event, "completedWords", "wordsByMove", "moveIndex",
                new Document("moveIndex", index)
                        .append("wordIds", event.get("wordIds"))
                        .append("occurredAt", event.get("occurredAt")));
    }

    /** Atomik güncelleme: tekrar gelen olay aynı sıradaki öğeyi değiştirir. */
    private void orderedEvent(Document event, String field, String legacy,
                              String indexField, Document item) {
        String userId = event.getString("userId");
        String date = event.getString("date");
        int number = event.getInteger("retryNumber", 0);
        if (userId == null || date == null) return;
        String id = userId + ":" + date + ":" + number;

        Document legacyItem = new Document(indexField,
                new Document("$toInt", "$$entry.k"))
                .append(field.equals("moves") ? "elapsedMs" : "wordIds",
                        "$$entry.v." + (field.equals("moves") ? "elapsedMs" : "wordIds"))
                .append("occurredAt", "$$entry.v.occurredAt");
        Document legacyList = new Document("$map", new Document("input",
                new Document("$objectToArray", new Document("$ifNull",
                        List.of("$" + legacy, new Document()))))
                .append("as", "entry").append("in", legacyItem));
        Document existing = new Document("$ifNull", List.of("$" + field, legacyList));
        Document filtered = new Document("$filter", new Document("input", existing)
                .append("as", "item")
                .append("cond", new Document("$ne",
                        List.of("$$item." + indexField, item.getInteger(indexField)))));
        Document appended = new Document("$concatArrays", List.of(filtered,
                List.of(new Document("$literal", item))));
        Document ordered = new Document("$sortArray", new Document("input", appended)
                .append("sortBy", new Document(indexField, 1)));

        Document fields = new Document("schemaVersion",
                new Document("$ifNull", List.of("$schemaVersion", 1)))
                .append("langCode", new Document("$ifNull", List.of("$langCode", "tr")))
                .append("userId", new Document("$ifNull", List.of("$userId", userId)))
                .append("date", new Document("$ifNull", List.of("$date", date)))
                .append("retryNumber", new Document("$ifNull", List.of("$retryNumber", number)))
                .append(field, ordered);
        int puzzleId = event.getInteger("puzzleId", 0);
        int revision = event.getInteger("revision", 0);
        if (puzzleId > 0) fields.append("puzzleId", puzzleId);
        if (revision > 0) fields.append("revision", revision);

        var updated = mongo.getCollection(COLLECTION).updateOne(
                new Document("_id", id)
                        .append("puzzleId", puzzleId)
                        .append("result.verified", true),
                List.of(new Document("$set", fields), new Document("$unset", legacy)));
        if (updated.getMatchedCount() != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Oyun sonucu artık bulunamadı.");
        }
    }

}
