package com.bundle.orbit.admin.reports;

import com.bundle.orbit.admin.levels.AdminLevelValidationHelper;
import com.bundle.orbit.stats.DailyStatsDocument;
import com.bundle.orbit.stats.daily.DailyStatsService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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
        AdminLevelValidationHelper.requireTurkish(lang);
        AdminLevelValidationHelper.parseIsoDate(date);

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

    public record AdminDailyStatsResponse(
            String date,
            String langCode,
            long started,
            long finished,
            long solved,
            long solvedExtra,
            long lost,
            Map<String, Long> movesLeft
    ) {}
}