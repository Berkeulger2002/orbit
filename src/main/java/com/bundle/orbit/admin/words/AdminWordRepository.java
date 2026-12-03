package com.bundle.orbit.admin.words;

import com.bundle.orbit.words.WordDocument;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.config.GameTime;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

@Repository
public class AdminWordRepository {
    private final MongoTemplate mongo;

    public AdminWordRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public WordPageResponse list(String search, String status,
            Integer tier, int page, int size) {
        Criteria criteria = Criteria.where("langCode").is("tr");
        if (!search.isEmpty()) {
            criteria.and("word").regex(Pattern.compile(
                    Pattern.quote(search)));
        }
        if (status != null) criteria.and("status").is(status);
        if (tier != null) criteria.and("tier").is(tier);
        Query query = Query.query(criteria);
        long total = mongo.count(query, WordDocument.class);
        query.with(Sort.by(Sort.Direction.ASC, "word"))
                .skip((long) page * size).limit(size);
        List<WordDocument> items = mongo.find(query, WordDocument.class);
        int totalPages = (int) Math.min(Integer.MAX_VALUE,
                (total + size - 1) / size);
        return new WordPageResponse(items, page, size, total, totalPages);
    }

    public WordDocument setStatus(String id, String status,
            String blockReason, Instant updatedAt) {
        return mongo.findAndModify(
                Query.query(Criteria.where("_id").is(id)
                        .and("langCode").is("tr")),
                new Update().set("status", status)
                        .set("blockReason", blockReason)
                        .set("updatedAt", updatedAt),
                FindAndModifyOptions.options().returnNew(true),
                WordDocument.class);
    }

    public WordDocument find(String id) {
        return mongo.findOne(Query.query(Criteria.where("_id").is(id)
                .and("langCode").is("tr")), WordDocument.class);
    }

    public WordUsageResponse upcomingUsage(String word) {
        String today = LocalDate.now(GameTime.ZONE).toString();
        Query query = Query.query(new Criteria().andOperator(
                Criteria.where("langCode").is("tr"),
                Criteria.where("status").in(LevelDocument.Status.DRAFT,
                        LevelDocument.Status.APPROVED),
                new Criteria().orOperator(Criteria.where("date").is(null),
                        Criteria.where("date").gte(today))));
        LinkedHashSet<String> dates = new LinkedHashSet<>();
        int spares = 0;
        for (LevelDocument level : mongo.find(query, LevelDocument.class)) {
            List<String> used = level.usedWords();
            if (used == null) {
                used = level.words().stream().map(entry -> {
                    StringBuilder value = new StringBuilder();
                    for (Integer cell : entry.cells()) value.append(level.solution().get(cell));
                    return value.toString();
                }).toList();
            }
            if (!used.contains(word)) continue;
            if (level.date() == null) spares++;
            else dates.add(level.date());
        }
        return new WordUsageResponse(word, dates.stream().sorted().toList(), spares);
    }
}
