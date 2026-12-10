package com.bundle.orbit.config;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.ReplaceOptions;
import java.util.List;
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

        ensureRunIndex();
        mongo.getCollection("daily-stats").createIndex(
                new Document("date", 1).append("langCode", 1),
                new IndexOptions().name("date_lang_unique").unique(true));
        mongo.getCollection("words").createIndex(
                new Document("langCode", 1).append("word", 1),
                new IndexOptions().name("language_word_unique").unique(true));
    }

    private void ensureRunIndex() {
        var runs = mongo.getCollection("runs");
        var legacyReplays = mongo.getCollection("legacy-replay-runs");

        // Eski tekrarlar yeni tek-oyun indeksine çarpışır. Önce kopyala,
        // sonra sil; yarıda kalan geçiş bir sonraki açılışta devam edebilir.
        for (Document run : runs.find(Filters.gt("retryNumber", 0))) {
            Object id = run.get("_id");
            legacyReplays.replaceOne(Filters.eq("_id", id), run,
                    new ReplaceOptions().upsert(true));
            runs.deleteOne(Filters.and(Filters.eq("_id", id),
                    Filters.gt("retryNumber", 0)));
        }

        Document duplicate = runs.aggregate(List.of(
                new Document("$group", new Document("_id",
                        new Document("userId", "$userId")
                                .append("date", "$date")
                                .append("revision", "$revision"))
                        .append("count", new Document("$sum", 1))),
                new Document("$match", new Document("count", new Document("$gt", 1))),
                new Document("$limit", 1)
        )).first();
        if (duplicate != null) {
            throw new IllegalStateException("runs içinde userId/date/revision çakışması var: "
                    + duplicate.get("_id")
                    + "; superseded kayıtları scripts/orbit_archive_superseded_runs.py ile inceleyin");
        }

        for (Document index : runs.listIndexes()) {
            if ("run_game_retry_unique".equals(index.getString("name"))) {
                runs.dropIndex("run_game_retry_unique");
                break;
            }
        }
        runs.createIndex(new Document("userId", 1).append("date", 1)
                        .append("revision", 1),
                new IndexOptions().name("run_user_day_revision_unique").unique(true));
    }
}
