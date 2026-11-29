package com.bundle.orbit.stats;

import com.bundle.orbit.auth.GuestAuthorizationService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class UserSummaryController {

    private static final ZoneId GAME_ZONE = ZoneId.of("Europe/Istanbul");

    private final UserStatsService userStatsService;
    private final GuestAuthorizationService guestAuthorizationService;

    public UserSummaryController(
            UserStatsService userStatsService,
            GuestAuthorizationService guestAuthorizationService
    ) {
        this.userStatsService = userStatsService;
        this.guestAuthorizationService = guestAuthorizationService;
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