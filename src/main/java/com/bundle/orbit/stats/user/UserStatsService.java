package com.bundle.orbit.stats.user;

import com.bundle.orbit.attempt.AttemptDocument;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.bundle.orbit.stats.UserStatsDocument;

@Service
public class UserStatsService {

    private static final ZoneId GAME_ZONE = ZoneId.of("Europe/Istanbul");

    private final MongoTemplate mongoTemplate;

    public UserStatsService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public void rebuild(String userId) {
        Query attemptsQuery = new Query(
                Criteria.where("userId").is(userId)
                        .and("retryNumber").is(0)
                        .and("result.verified").is(true)
        ).with(Sort.by(Sort.Direction.ASC, "date"));

        List<AttemptDocument> attempts = mongoTemplate.find(
                attemptsQuery,
                AttemptDocument.class
        );

        Map<String, Long> distribution = emptyDistribution();

        long played = 0;
        long solved = 0;
        long currentStreak = 0;
        long bestStreak = 0;

        LocalDate previousPlayedDay = null;
        String lastSolvedDate = null;
        String lastPlayedDate = null;

        for (AttemptDocument attempt : attempts) {
            LocalDate day = LocalDate.parse(attempt.date());
            played++;

            switch (attempt.status()) {
                case SOLVED -> {
                    solved++;

                    currentStreak = continuesStreak(
                            previousPlayedDay,
                            day,
                            currentStreak
                    ) ? currentStreak + 1 : 1;

                    bestStreak = Math.max(bestStreak, currentStreak);
                    lastSolvedDate = attempt.date();

                    distribution.merge(
                            String.valueOf(attempt.movesLeft()),
                            1L,
                            Long::sum
                    );
                }
                case SOLVED_EXTRA -> {
                    solved++;

                    currentStreak = continuesStreak(
                            previousPlayedDay,
                            day,
                            currentStreak
                    ) ? currentStreak + 1 : 1;

                    bestStreak = Math.max(bestStreak, currentStreak);
                    lastSolvedDate = attempt.date();

                    distribution.merge("extra", 1L, Long::sum);
                }
                case LOST -> {
                    currentStreak = 0;
                    distribution.merge("lost", 1L, Long::sum);
                }
                case PLAYING -> throw new IllegalStateException(
                        "PLAYING kaydı doğrulanmış sonuç olamaz."
                );
            }

            previousPlayedDay = day;
            lastPlayedDate = attempt.date();
        }

        LocalDate today = LocalDate.now(GAME_ZONE);

        if (previousPlayedDay != null
                && previousPlayedDay.isBefore(today.minusDays(1))) {
            currentStreak = 0;
        }

        Update update = new Update()
                .set("played", played)
                .set("solved", solved)
                .set("currentStreak", currentStreak)
                .set("bestStreak", bestStreak)
                .set("lastSolvedDate", lastSolvedDate)
                .set("lastPlayedDate", lastPlayedDate)
                .set("distribution", distribution);

        mongoTemplate.upsert(
                new Query(Criteria.where("userId").is(userId)),
                update,
                UserStatsDocument.class
        );
    }

    public UserStatsDocument getForUser(String userId) {
        UserStatsDocument stats = mongoTemplate.findOne(
                new Query(Criteria.where("userId").is(userId)),
                UserStatsDocument.class
        );

        return stats != null ? stats : new UserStatsDocument(userId);
    }

    private boolean continuesStreak(
            LocalDate previousPlayedDay,
            LocalDate day,
            long currentStreak
    ) {
        return previousPlayedDay != null
                && previousPlayedDay.plusDays(1).equals(day)
                && currentStreak > 0;
    }

    private Map<String, Long> emptyDistribution() {
        Map<String, Long> distribution = new LinkedHashMap<>();

        for (int moves = 5; moves >= 0; moves--) {
            distribution.put(String.valueOf(moves), 0L);
        }

        distribution.put("extra", 0L);
        distribution.put("lost", 0L);

        return distribution;
    }
}
