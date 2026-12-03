package com.bundle.orbit.admin.reports;

import com.bundle.orbit.level.LevelDocument;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

@Repository
public class AdminOverviewRepository {
    private final MongoTemplate mongo;

    public AdminOverviewRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public List<LevelDocument> activeDays(String lang) {
        Query query = Query.query(Criteria.where("langCode").is(lang)
                        .and("date").ne(null)
                        .and("status").ne(LevelDocument.Status.RETIRED))
                .with(Sort.by(Sort.Direction.DESC, "date"));
        return mongo.find(query, LevelDocument.class);
    }
}
