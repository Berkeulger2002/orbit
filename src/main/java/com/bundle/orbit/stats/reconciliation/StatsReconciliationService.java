package com.bundle.orbit.stats.reconciliation;

import com.bundle.orbit.attempt.RunDocument;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.bundle.orbit.stats.DailyStatsDocument;
import com.bundle.orbit.stats.user.UserStatsService;

@Service
public class StatsReconciliationService {

    private final MongoTemplate mongoTemplate;
    private final UserStatsService userStatsService;

    public StatsReconciliationService(
            MongoTemplate mongoTemplate,
            UserStatsService userStatsService
    ) {
        this.mongoTemplate = mongoTemplate;
        this.userStatsService = userStatsService;
    }

    public void reconcileDay(String date) {
        // Hatalı bir tarihle onarım yapılmasını önler.
        LocalDate.parse(date);

        List<RunDocument> attempts = mongoTemplate.find(
                new Query(Criteria.where("date").is(date)
                        .and("superseded").ne(true)
                        .and("retryNumber").is(0)),
                RunDocument.class
        );

        long started = attempts.size();
        long finished = 0;
        long solved = 0;
        long solvedExtra = 0;
        long lost = 0;

        Map<String, Long> movesLeft = new LinkedHashMap<>();

        for (int moves = 5; moves >= 0; moves--) {
            movesLeft.put(String.valueOf(moves), 0L);
        }

        Set<String> verifiedUsers = new HashSet<>();

        for (RunDocument attempt : attempts) {
            if (!Boolean.TRUE.equals(attempt.verified())) {
                continue;
            }

            finished++;
            verifiedUsers.add(attempt.userId());

            switch (attempt.status()) {
                case SOLVED -> {
                    solved++;
                    movesLeft.merge(
                            String.valueOf(attempt.movesLeft()),
                            1L,
                            Long::sum
                    );
                }
                case SOLVED_EXTRA -> solvedExtra++;
                case LOST -> lost++;
                case PLAYING -> throw new IllegalStateException(
                        "PLAYING kaydı doğrulanmış sonuç olamaz."
                );
            }
        }

        Update update = new Update()
                .set("started", started)
                .set("finished", finished)
                .set("solved", solved)
                .set("solvedExtra", solvedExtra)
                .set("lost", lost)
                .set("movesLeft", movesLeft);

        mongoTemplate.upsert(
                new Query(
                        Criteria.where("date").is(date)
                                .and("langCode").is("tr")
                ),
                update,
                DailyStatsDocument.class
        );

        for (String userId : verifiedUsers) {
            userStatsService.rebuild(userId);
        }
    }
}
