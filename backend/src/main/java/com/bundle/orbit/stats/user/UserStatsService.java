package com.bundle.orbit.stats.user;

import com.bundle.orbit.attempt.RunDocument;
import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.stats.UserStatsDocument;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

@Service
public class UserStatsService {

    private final MongoTemplate mongoTemplate;

    public UserStatsService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public void recordVerifiedResult(String userId, String date,
                                     RunDocument.Status status, int movesLeft) {
        recordVerifiedResult(userId, date, status, movesLeft, false);
    }

    public void recordVerifiedResult(String userId, String date,
                                     RunDocument.Status status, int movesLeft, boolean archive) {
        if (status == RunDocument.Status.PLAYING) {
            throw new IllegalArgumentException("PLAYING sonuç değildir.");
        }

        UserStatsDocument previous = getForUser(userId);
        String lastPlayed = previous.lastPlayedDate();

        if (!archive && lastPlayed != null && date.compareTo(lastPlayed) <= 0) {
            rebuild(userId);
            return;
        }

        boolean solved = status == RunDocument.Status.SOLVED
                || status == RunDocument.Status.SOLVED_EXTRA;

        Map<String, Long> distribution = emptyDistribution();
        if (previous.distribution() != null) {
            previous.distribution().forEach((k, v) -> {
                if (v != null) {
                    distribution.put(k, v.longValue());
                }
            });
        }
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
                .set("distribution", distribution);

        if (!archive) {
            long streak = solved
                    ? (continuesStreak(
                    lastPlayed == null ? null : LocalDate.parse(lastPlayed),
                    LocalDate.parse(date),
                    previous.currentStreak())
                    ? previous.currentStreak() + 1 : 1)
                    : 0;
            update.set("currentStreak", streak)
                    .set("bestStreak", Math.max(previous.bestStreak(), streak))
                    .set("lastPlayedDate", date);
            if (solved) {
                update.set("lastSolvedDate", date);
            }
        }

        mongoTemplate.upsert(
                new Query(Criteria.where("_id").is(userId)),
                update,
                UserStatsDocument.class
        );
    }

    public void rebuild(String userId) {
        Query attemptsQuery = new Query(
                Criteria.where("userId").is(userId)
                        .and("retryNumber").is(0)
                        .and("superseded").ne(true)
                        .and("result.verified").is(true)
        ).with(Sort.by(Sort.Direction.ASC, "date"));

        List<RunDocument> attempts = mongoTemplate.find(attemptsQuery, RunDocument.class);
        Map<String, Long> distribution = emptyDistribution();

        long played = 0;
        long solved = 0;
        long currentStreak = 0;
        long bestStreak = 0;

        LocalDate previousPlayedDay = null;
        String lastSolvedDate = null;
        String lastPlayedDate = null;

        for (RunDocument attempt : attempts) {
            boolean isArchive = Boolean.TRUE.equals(attempt.archive());
            LocalDate day = LocalDate.parse(attempt.date());
            played++;

            switch (attempt.status()) {
                case SOLVED -> {
                    solved++;
                    distribution.merge(String.valueOf(attempt.movesLeft()), 1L, Long::sum);
                    if (!isArchive) {
                        currentStreak = continuesStreak(previousPlayedDay, day, currentStreak)
                                ? currentStreak + 1 : 1;
                        bestStreak = Math.max(bestStreak, currentStreak);
                        lastSolvedDate = attempt.date();
                    }
                }
                case SOLVED_EXTRA -> {
                    solved++;
                    distribution.merge("extra", 1L, Long::sum);
                    if (!isArchive) {
                        currentStreak = continuesStreak(previousPlayedDay, day, currentStreak)
                                ? currentStreak + 1 : 1;
                        bestStreak = Math.max(bestStreak, currentStreak);
                        lastSolvedDate = attempt.date();
                    }
                }
                case LOST -> {
                    distribution.merge("lost", 1L, Long::sum);
                    if (!isArchive) {
                        currentStreak = 0;
                    }
                }
                case PLAYING -> throw new IllegalStateException(
                        "PLAYING kaydı doğrulanmış sonuç olamaz."
                );
            }

            if (!isArchive) {
                previousPlayedDay = day;
                lastPlayedDate = attempt.date();
            }
        }

        LocalDate today = LocalDate.now(GameTime.ZONE);
        if (previousPlayedDay != null && previousPlayedDay.isBefore(today.minusDays(1))) {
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