package com.bundle.orbit.stats.user;

import com.bundle.orbit.run.persistence.RunDocument;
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

        Map<String, Integer> distribution = emptyDistribution();
        if (previous.distribution() != null) {
            previous.distribution().forEach((k, v) -> {
                if (v != null) {
                    distribution.put(k, v);
                }
            });
        }
        String bucket = switch (status) {
            case SOLVED -> String.valueOf(movesLeft);
            case SOLVED_EXTRA -> "extra";
            case LOST -> "lost";
            case PLAYING -> throw new IllegalStateException();
        };
        distribution.merge(bucket, 1, Math::addExact);

        Update update = new Update()
                .set("played", Math.addExact(previous.played(), 1))
                .set("solved", Math.addExact(previous.solved(), solved ? 1 : 0))
                .set("distribution", distribution);

        if (!archive) {
            int streak = solved
                    ? (continuesStreak(
                    lastPlayed == null ? null : LocalDate.parse(lastPlayed),
                    LocalDate.parse(date),
                    previous.currentStreak())
                    ? Math.addExact(previous.currentStreak(), 1) : 1)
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
                        .and("superseded").ne(true)
                        .and("result.verified").is(true)
        ).with(Sort.by(Sort.Direction.ASC, "date"));

        List<RunDocument> attempts = mongoTemplate.find(attemptsQuery, RunDocument.class);
        Map<String, Integer> distribution = emptyDistribution();

        int played = 0;
        int solved = 0;
        int currentStreak = 0;
        int bestStreak = 0;

        LocalDate previousPlayedDay = null;
        String lastSolvedDate = null;
        String lastPlayedDate = null;

        for (RunDocument attempt : attempts) {
            boolean isArchive = Boolean.TRUE.equals(attempt.archive());
            LocalDate day = LocalDate.parse(attempt.date());
            played = Math.addExact(played, 1);

            switch (attempt.status()) {
                case SOLVED -> {
                    solved = Math.addExact(solved, 1);
                    distribution.merge(String.valueOf(attempt.movesLeft()), 1, Math::addExact);
                    if (!isArchive) {
                        currentStreak = continuesStreak(previousPlayedDay, day, currentStreak)
                                ? Math.addExact(currentStreak, 1) : 1;
                        bestStreak = Math.max(bestStreak, currentStreak);
                        lastSolvedDate = attempt.date();
                    }
                }
                case SOLVED_EXTRA -> {
                    solved = Math.addExact(solved, 1);
                    distribution.merge("extra", 1, Math::addExact);
                    if (!isArchive) {
                        currentStreak = continuesStreak(previousPlayedDay, day, currentStreak)
                                ? Math.addExact(currentStreak, 1) : 1;
                        bestStreak = Math.max(bestStreak, currentStreak);
                        lastSolvedDate = attempt.date();
                    }
                }
                case LOST -> {
                    distribution.merge("lost", 1, Math::addExact);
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
            int currentStreak
    ) {
        return previousPlayedDay != null
                && previousPlayedDay.plusDays(1).equals(day)
                && currentStreak > 0;
    }

    private Map<String, Integer> emptyDistribution() {
        Map<String, Integer> distribution = new LinkedHashMap<>();
        for (int moves = 5; moves >= 0; moves--) {
            distribution.put(String.valueOf(moves), 0);
        }
        distribution.put("extra", 0);
        distribution.put("lost", 0);
        return distribution;
    }
}
