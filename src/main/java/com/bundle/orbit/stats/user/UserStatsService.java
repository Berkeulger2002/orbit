package com.bundle.orbit.stats.user;

import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.attempt.RunDocument;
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

    private static final ZoneId GAME_ZONE = GameTime.ZONE;

    private final MongoTemplate mongoTemplate;

    public UserStatsService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public void recordVerifiedResult(String userId, String date,
            RunDocument.Status status, int movesLeft) {
        if (status == RunDocument.Status.PLAYING) {
            throw new IllegalArgumentException("PLAYING sonuç değildir.");
        }
        UserStatsDocument previous = getForUser(userId);
        String lastPlayed = previous.lastPlayedDate();

        // Geçmiş arşiv günleri sıranın ortasına eklenebilir; o durumda
        // seriyi doğru tutmak için yalnızca bu istisnada yeniden hesapla.
        if (lastPlayed != null && date.compareTo(lastPlayed) <= 0) {
            rebuild(userId);
            return;
        }

        boolean solved = status == RunDocument.Status.SOLVED
                || status == RunDocument.Status.SOLVED_EXTRA;
        long streak = solved
                ? (lastPlayed != null
                        && LocalDate.parse(lastPlayed).plusDays(1)
                                .equals(LocalDate.parse(date))
                        && previous.currentStreak() > 0
                        ? previous.currentStreak() + 1 : 1)
                : 0;
        Map<String, Long> distribution = new LinkedHashMap<>(
                previous.distribution() == null
                        ? emptyDistribution() : previous.distribution());
        String bucket = switch (status) {
            case SOLVED -> String.valueOf(movesLeft);
            case SOLVED_EXTRA -> "extra";
            case LOST -> "lost";
            case PLAYING -> throw new IllegalStateException();
        };
        distribution.merge(bucket, 1L, Long::sum);

        Update update = new Update()
                .set("played", previous.played() + 1)
                .set("solved", previous.solved() + (solved ? 1 : 0))
                .set("currentStreak", streak)
                .set("bestStreak", Math.max(previous.bestStreak(), streak))
                .set("lastPlayedDate", date)
                .set("distribution", distribution);
        if (solved) update.set("lastSolvedDate", date);
        mongoTemplate.upsert(new Query(Criteria.where("_id").is(userId)),
                update, UserStatsDocument.class);
    }

    public void rebuild(String userId) {
        Query attemptsQuery = new Query(
                Criteria.where("userId").is(userId)
                        .and("retryNumber").is(0)
                        .and("superseded").ne(true)
                        .and("result.verified").is(true)
        ).with(Sort.by(Sort.Direction.ASC, "date"));

        List<RunDocument> attempts = mongoTemplate.find(
                attemptsQuery,
                RunDocument.class
        );

        Map<String, Long> distribution = emptyDistribution();

        long played = 0;
        long solved = 0;
        long currentStreak = 0;
        long bestStreak = 0;

        LocalDate previousPlayedDay = null;
        String lastSolvedDate = null;
        String lastPlayedDate = null;

        for (RunDocument attempt : attempts) {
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
                new Query(Criteria.where("_id").is(userId)),
                update,
                UserStatsDocument.class
        );
    }

    public UserStatsDocument getForUser(String userId) {
        UserStatsDocument stats = mongoTemplate.findOne(
                new Query(Criteria.where("_id").is(userId)),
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
