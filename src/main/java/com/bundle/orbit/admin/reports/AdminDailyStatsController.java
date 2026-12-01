package com.bundle.orbit.admin.reports;

import com.bundle.orbit.stats.DailyStatsDocument;
import com.bundle.orbit.stats.daily.DailyStatsService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/stats")
public class AdminDailyStatsController {

    private final DailyStatsService dailyStatsService;

    public AdminDailyStatsController(DailyStatsService dailyStatsService) {
        this.dailyStatsService = dailyStatsService;
    }

    @GetMapping
    public ResponseEntity<AdminDailyStatsResponse> getStats(
            @RequestParam String date,
            @RequestParam(defaultValue = "tr") String lang
    ) {
        validate(date, lang);

        DailyStatsDocument stats = dailyStatsService.getForDate(date, lang);
        Map<String, Long> savedMoves = stats.movesLeft();
        Map<String, Long> movesLeft = new LinkedHashMap<>();

        for (int moves = 5; moves >= 0; moves--) {
            String key = String.valueOf(moves);
            movesLeft.put(
                    key,
                    savedMoves == null ? 0L : savedMoves.getOrDefault(key, 0L)
            );
        }

        AdminDailyStatsResponse response = new AdminDailyStatsResponse(
                date,
                lang,
                stats.started(),
                stats.finished(),
                stats.solved(),
                stats.solvedExtra(),
                stats.lost(),
                movesLeft
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    private void validate(String date, String lang) {
        if (!"tr".equals(lang)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Şu anda yalnızca tr dili destekleniyor."
            );
        }

        try {
            LocalDate parsed = LocalDate.parse(date);

            if (!parsed.toString().equals(date)) {
                throw new DateTimeParseException(
                        "Geçersiz tarih biçimi.", date, 0
                );
            }
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "date YYYY-MM-DD biçiminde olmalıdır."
            );
        }
    }

    public record AdminDailyStatsResponse(
            String date,
            String langCode,
            long started,
            long finished,
            long solved,
            long solvedExtra,
            long lost,
            Map<String, Long> movesLeft
    ) {
    }
}
