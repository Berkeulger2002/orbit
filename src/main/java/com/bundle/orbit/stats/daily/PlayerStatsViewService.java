package com.bundle.orbit.stats.daily;

import com.bundle.orbit.config.GameTime;
import com.bundle.orbit.auth.GuestAuthorizationService;
import com.bundle.orbit.stats.DailyStatsDocument;
import com.bundle.orbit.stats.UserStatsDocument;
import com.bundle.orbit.stats.user.UserStatsService;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PlayerStatsViewService {
    private static final ZoneId GAME_ZONE = GameTime.ZONE;
    private final DailyStatsService dailyStatsService;
    private final UserStatsService userStatsService;
    private final GuestAuthorizationService authorization;

    public PlayerStatsViewService(DailyStatsService dailyStatsService,
            UserStatsService userStatsService,
            GuestAuthorizationService authorization) {
        this.dailyStatsService = dailyStatsService;
        this.userStatsService = userStatsService;
        this.authorization = authorization;
    }

    public StatsResponse getStats(String date, String lang) {
        validate(date, lang);
        DailyStatsDocument stats = dailyStatsService.getForDate(date, lang);
        Map<String, Long> distribution = new LinkedHashMap<>();
        Map<String, Long> savedMoves = stats.movesLeft();
        for (int moves = 5; moves >= 0; moves--) {
            String key = String.valueOf(moves);
            distribution.put(key,
                    savedMoves == null ? 0L : savedMoves.getOrDefault(key, 0L));
        }
        return new StatsResponse(stats.finished(), stats.solved(),
                stats.solvedExtra(), stats.lost(), distribution);
    }

    public UserSummaryResponse getSummary(String bearer, String userId) {
        if (userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "userId boş olamaz.");
        }
        authorization.requireSameUser(bearer, userId);
        UserStatsDocument stats = userStatsService.getForUser(userId);
        Map<String, Integer> saved = stats.distribution();
        if (saved == null) saved = Map.of();
        Map<String, Long> distribution = new LinkedHashMap<>();
        for (int moves = 5; moves >= 0; moves--) {
            String key = String.valueOf(moves);
            distribution.put(key, saved.getOrDefault(key, 0).longValue());
        }
        distribution.put("extra", saved.getOrDefault("extra", 0).longValue());
        distribution.put("lost", saved.getOrDefault("lost", 0).longValue());

        long currentStreak = stats.currentStreak();
        String lastPlayedDate = stats.lastPlayedDate();
        if (lastPlayedDate == null || LocalDate.parse(lastPlayedDate)
                .isBefore(LocalDate.now(GAME_ZONE).minusDays(1))) {
            currentStreak = 0;
        }
        return new UserSummaryResponse(stats.played(), stats.solved(),
                currentStreak, stats.bestStreak(), distribution,
                lastPlayedDate);
    }

    private void validate(String date, String lang) {
        try {
            LocalDate.parse(date);
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "date alanı YYYY-MM-DD biçiminde olmalıdır.");
        }
        if (!"tr".equals(lang)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Şu anda yalnızca tr dili destekleniyor.");
        }
    }

    public record StatsResponse(long finished, long solved,
            long solvedExtra, long lost, Map<String, Long> movesLeft) {}

    public record UserSummaryResponse(long played, long solved,
            long currentStreak, long bestStreak,
            Map<String, Long> distribution, String lastPlayed) {}
}
