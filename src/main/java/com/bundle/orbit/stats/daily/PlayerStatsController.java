package com.bundle.orbit.stats.daily;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

import com.bundle.orbit.stats.DailyStatsDocument;
import com.bundle.orbit.stats.UserStatsDocument;
import com.bundle.orbit.stats.user.UserStatsService;
import com.bundle.orbit.auth.GuestAuthorizationService;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.RequestHeader;

@RestController
@RequestMapping("/api")
public class PlayerStatsController {
    private static final ZoneId GAME_ZONE = ZoneId.of("Europe/Istanbul");

    private final DailyStatsService dailyStatsService;
    private final UserStatsService userStatsService;
    private final GuestAuthorizationService guestAuthorizationService;

    public PlayerStatsController(DailyStatsService dailyStatsService,
            UserStatsService userStatsService,
            GuestAuthorizationService guestAuthorizationService) {
        this.dailyStatsService = dailyStatsService;
        this.userStatsService = userStatsService;
        this.guestAuthorizationService = guestAuthorizationService;
    }

    @GetMapping("/stats")
    public ResponseEntity<StatsResponse> getStats(
            @RequestParam String date,
            @RequestParam(defaultValue = "tr") String lang
    ) {
        validate(date, lang);

        DailyStatsDocument stats = dailyStatsService.getForDate(date, lang);

        Map<String, Long> distribution = new LinkedHashMap<>();
        Map<String, Long> savedMoves = stats.movesLeft();

        for (int moves = 5; moves >= 0; moves--) {
            String key = String.valueOf(moves);
            distribution.put(
                    key,
                    savedMoves == null ? 0L : savedMoves.getOrDefault(key, 0L)
            );
        }

        StatsResponse response = new StatsResponse(
                stats.finished(),
                stats.solved(),
                stats.solvedExtra(),
                stats.lost(),
                distribution
        );

        return ResponseEntity.ok()
                .cacheControl(
                        CacheControl.maxAge(Duration.ofSeconds(60))
                                .cachePublic()
                )
                .body(response);
    }

    private void validate(String date, String lang) {
        try {
            LocalDate.parse(date);
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "date alanı YYYY-MM-DD biçiminde olmalıdır."
            );
        }

        if (!"tr".equals(lang)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Şu anda yalnızca tr dili destekleniyor."
            );
        }
    }

    public record StatsResponse(
            long finished,
            long solved,
            long solvedExtra,
            long lost,
            Map<String, Long> movesLeft
    ) {
    }

    @GetMapping("/user-summary")
    public UserSummaryResponse getSummary(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String authorization,
            @RequestParam String userId
    ) {
        if (userId.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "userId boş olamaz."
            );
        }

        guestAuthorizationService.requireSameUser(
                authorization,
                userId
        );

        UserStatsDocument stats = userStatsService.getForUser(userId);
        Map<String, Long> savedDistribution = stats.distribution();

        if (savedDistribution == null) {
            savedDistribution = Map.of();
        }

        Map<String, Long> distribution = new LinkedHashMap<>();

        for (int moves = 5; moves >= 0; moves--) {
            String key = String.valueOf(moves);
            distribution.put(
                    key,
                    savedDistribution.getOrDefault(key, 0L)
            );
        }

        distribution.put(
                "extra",
                savedDistribution.getOrDefault("extra", 0L)
        );
        distribution.put(
                "lost",
                savedDistribution.getOrDefault("lost", 0L)
        );

        long currentStreak = stats.currentStreak();
        String lastPlayedDate = stats.lastPlayedDate();

        // Dün oynayan oyuncunun serisi sürer. Daha eski son oyun,
        // arada kaçırılmış bir bulmaca günü olduğu anlamına gelir.
        if (lastPlayedDate == null
                || LocalDate.parse(lastPlayedDate)
                .isBefore(LocalDate.now(GAME_ZONE).minusDays(1))) {
            currentStreak = 0;
        }

        return new UserSummaryResponse(
                stats.played(),
                stats.solved(),
                currentStreak,
                stats.bestStreak(),
                distribution,
                lastPlayedDate
        );
    }

    public record UserSummaryResponse(
            long played,
            long solved,
            long currentStreak,
            long bestStreak,
            Map<String, Long> distribution,
            String lastPlayed
    ) {
    }
}