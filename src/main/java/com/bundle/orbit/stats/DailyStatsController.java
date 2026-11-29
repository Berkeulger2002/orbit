package com.bundle.orbit.stats;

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
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class DailyStatsController {

    private final DailyStatsService dailyStatsService;

    public DailyStatsController(DailyStatsService dailyStatsService) {
        this.dailyStatsService = dailyStatsService;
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
}