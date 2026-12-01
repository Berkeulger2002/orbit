package com.bundle.orbit.stats.daily;

import com.bundle.orbit.attempt.AttemptDocument;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

import com.bundle.orbit.stats.DailyStatsDocument;

@Service
public class DailyStatsService {

    private final MongoTemplate mongoTemplate;

    public DailyStatsService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public void recordStart(String date, String langCode) {
        Update update = new Update().inc("started", 1);

        mongoTemplate.upsert(
                queryFor(date, langCode),
                update,
                DailyStatsDocument.class
        );
    }

    public void recordVerifiedResult(
            String date,
            String langCode,
            AttemptDocument.Status status,
            int movesLeft
    ) {
        Update update = new Update().inc("finished", 1);

        switch (status) {
            case SOLVED -> {
                update.inc("solved", 1);
                update.inc("movesLeft." + movesLeft, 1);
            }
            case SOLVED_EXTRA -> update.inc("solvedExtra", 1);
            case LOST -> update.inc("lost", 1);
            case PLAYING -> throw new IllegalArgumentException(
                    "PLAYING tamamlanmış bir sonuç değildir."
            );
        }

        mongoTemplate.upsert(
                queryFor(date, langCode),
                update,
                DailyStatsDocument.class
        );
    }

    public void resetDay(String date, String langCode) {
        Map<String, Long> emptyMovesLeft = new LinkedHashMap<>();

        for (int moves = 5; moves >= 0; moves--) {
            emptyMovesLeft.put(String.valueOf(moves), 0L);
        }

        Update update = new Update()
                .set("started", 0L)
                .set("finished", 0L)
                .set("solved", 0L)
                .set("solvedExtra", 0L)
                .set("lost", 0L)
                .set("movesLeft", emptyMovesLeft);

        mongoTemplate.upsert(
                queryFor(date, langCode),
                update,
                DailyStatsDocument.class
        );
    }

    public DailyStatsDocument getForDate(String date, String langCode) {
        DailyStatsDocument stats = mongoTemplate.findOne(
                queryFor(date, langCode),
                DailyStatsDocument.class
        );

        if (stats != null) {
            return stats;
        }

        return new DailyStatsDocument(
                null,
                date,
                langCode,
                0,
                0,
                0,
                0,
                0,
                java.util.Map.of()
        );
    }

    private Query queryFor(String date, String langCode) {
        return new Query(
                Criteria.where("date").is(date)
                        .and("langCode").is(langCode)
        );
    }
}
