package com.bundle.orbit.config;

import com.mongodb.client.model.IndexOptions;
import org.bson.Document;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

@Component
public class DatabaseIndexes {
    private final MongoTemplate mongo;

    public DatabaseIndexes(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ensureIndexes() {
        var levels = mongo.getCollection("levels");
        levels.createIndex(new Document("date", 1).append("langCode", 1),
                new IndexOptions().name("approved_day_language_unique")
                        .unique(true)
                        .partialFilterExpression(new Document("status", "APPROVED")
                                .append("date", new Document("$type", "string"))));
        levels.createIndex(new Document("langCode", 1).append("createdAt", 1),
                new IndexOptions().name("spare_language_created_at")
                        .partialFilterExpression(new Document("date", null)));

        // Arşiv tekrarları ve aynı güne ait yeni revizyonlar ayrı kayıt olmalıdır.
        mongo.getCollection("runs").createIndex(
                new Document("userId", 1).append("date", 1)
                        .append("puzzleId", 1).append("revision", 1)
                        .append("retryNumber", 1),
                new IndexOptions().name("run_game_retry_unique").unique(true));
        mongo.getCollection("daily-stats").createIndex(
                new Document("date", 1).append("langCode", 1),
                new IndexOptions().name("date_lang_unique").unique(true));
        mongo.getCollection("words").createIndex(
                new Document("langCode", 1).append("word", 1),
                new IndexOptions().name("language_word_unique").unique(true));
    }
}
