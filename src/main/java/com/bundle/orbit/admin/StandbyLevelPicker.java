package com.bundle.orbit.admin;

import com.bundle.orbit.level.StandbyLevelDocument;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class StandbyLevelPicker {

    private final MongoTemplate mongoTemplate;

    public StandbyLevelPicker(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public Optional<StandbyLevelDocument> findOldestApproved(String langCode) {
        Query query = new Query(
                Criteria.where("langCode").is(langCode)
                        .and("approvedAt").ne(null)
        );

        query.with(Sort.by(Sort.Direction.ASC, "createdAt"));

        StandbyLevelDocument level = mongoTemplate.findOne(
                query,
                StandbyLevelDocument.class
        );

        return Optional.ofNullable(level);
    }
}