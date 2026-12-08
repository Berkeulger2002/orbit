package com.bundle.orbit.admin.levels;

import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.persistence.LevelRepository;
import com.bundle.orbit.words.WordDocument;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
public class AdminStandbyLevelRepository {
    private final LevelRepository levels;
    private final MongoTemplate mongo;

    public AdminStandbyLevelRepository(LevelRepository levels, MongoTemplate mongo) {
        this.levels = levels;
        this.mongo = mongo;
    }

    public Page<LevelDocument> list(String lang, int page, int size) {
        return levels.findByDateIsNullAndLangCodeOrderByCreatedAtAsc(
                lang, PageRequest.of(page, size));
    }

    public LevelDocument insert(LevelDocument candidate) {
        return mongo.insert(candidate);
    }

    public LevelDocument findUndated(String id) {
        return mongo.findOne(
                Query.query(Criteria.where("_id").is(id).and("date").is(null)),
                LevelDocument.class
        );
    }

    public List<LevelDocument> candidatesForDate(String date) {
        Query query = Query.query(Criteria.where("date").is(null)
                        .and("langCode").is("tr")
                        .and("generation.targetDate").is(date))
                .with(Sort.by(Sort.Direction.ASC, "createdAt"))
                .limit(3);
        return mongo.find(query, LevelDocument.class);
    }

    public LevelDocument approveDraft(String id, Instant now) {
        Query query = Query.query(Criteria.where("_id").is(id)
                .and("date").is(null)
                .and("approvedAt").is(null)
                .and("status").is(LevelDocument.Status.DRAFT));
        Update update = new Update()
                .set("status", LevelDocument.Status.APPROVED)
                .set("approvedAt", now)
                .set("approvedBy", AdminLevelValidationHelper.ADMIN_ACTOR);
        return mongo.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                LevelDocument.class
        );
    }

    public LevelDocument removeUndated(String id) {
        return mongo.findAndRemove(
                Query.query(Criteria.where("_id").is(id).and("date").is(null)),
                LevelDocument.class
        );
    }

    public long countApprovedWords(String langCode, Collection<String> words) {
        return mongo.count(
                Query.query(Criteria.where("langCode").is(langCode)
                        .and("word").in(words)
                        .and("status").is("ok")),
                WordDocument.class
        );
    }
}