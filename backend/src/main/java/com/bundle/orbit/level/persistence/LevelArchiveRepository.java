package com.bundle.orbit.level.persistence;

import java.util.List;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

@Repository
public class LevelArchiveRepository {
    private final MongoTemplate mongo;

    public LevelArchiveRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public List<Document> publishedThrough(String lang, String today) {
        Query query = Query.query(Criteria.where("langCode").is(lang)
                        .and("status").is("APPROVED").and("date").lte(today))
                .with(Sort.by(Sort.Direction.DESC, "date"));
        query.fields().include("date").include("puzzleId");
        return mongo.find(query, Document.class, "levels");
    }

    public List<Document> firstRunsThrough(String userId, String today) {
        Query query = Query.query(Criteria.where("userId").is(userId)
                .and("retryNumber").is(0)
                .and("superseded").ne(true)
                .and("date").lte(today));
        query.fields().include("date").include("result.status");
        return mongo.find(query, Document.class, "runs");
    }
}
