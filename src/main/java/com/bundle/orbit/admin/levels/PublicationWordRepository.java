package com.bundle.orbit.admin.levels;

import com.bundle.orbit.words.WordDocument;
import java.util.Collection;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

@Repository
public class PublicationWordRepository {
    private final MongoTemplate mongo;

    public PublicationWordRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public long countApproved(String langCode, Collection<String> words) {
        return mongo.count(Query.query(Criteria.where("langCode").is(langCode)
                .and("word").in(words).and("status").is("ok")),
                WordDocument.class);
    }
}
