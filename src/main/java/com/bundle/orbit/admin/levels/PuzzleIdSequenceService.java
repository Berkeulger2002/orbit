package com.bundle.orbit.admin.levels;

import org.bson.Document;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

@Service
public class PuzzleIdSequenceService {

    private static final String COLLECTION = "counters";
    private static final String COUNTER_ID = "puzzle-id";

    private final MongoTemplate mongoTemplate;

    public PuzzleIdSequenceService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public int nextPuzzleId() {
        initializeIfMissing();

        Query query = new Query(Criteria.where("_id").is(COUNTER_ID));
        Document updated = mongoTemplate.findAndModify(
                query,
                new Update().inc("value", 1L),
                FindAndModifyOptions.options().returnNew(true),
                Document.class,
                COLLECTION
        );

        if (updated == null || !(updated.get("value") instanceof Number number)) {
            throw new IllegalStateException("Puzzle numarası üretilemedi.");
        }

        return Math.toIntExact(number.longValue());
    }

    private void initializeIfMissing() {
        Query query = new Query(Criteria.where("_id").is(COUNTER_ID));
        if (mongoTemplate.findOne(query, Document.class, COLLECTION) != null) {
            return;
        }

        long highest = highestPuzzleId();
        try {
            mongoTemplate.insert(
                    new Document("_id", COUNTER_ID).append("value", highest),
                    COLLECTION
            );
        } catch (DuplicateKeyException ignored) {
            // Başka bir istek sayacı önce oluşturdu.
        }
    }

    private long highestPuzzleId() {
        Query query = new Query()
                .with(Sort.by(Sort.Direction.DESC, "puzzleId"))
                .limit(1);

        Document document = mongoTemplate.findOne(query, Document.class, "levels");
        if (document == null) {
            return 0;
        }

        Object value = document.get("puzzleId");
        return value instanceof Number number ? number.longValue() : 0;
    }
}