package com.bundle.orbit.stats.daily;

import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class PlayerStatsController {
    private final PlayerStatsViewService service;

    public PlayerStatsController(PlayerStatsViewService service) {
        this.service = service;
    }

    @GetMapping("/stats")
    public ResponseEntity<PlayerStatsViewService.StatsResponse> getStats(
            @RequestParam String date,
            @RequestParam(defaultValue = "tr") String lang) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofSeconds(60))
                        .cachePublic())
                .body(service.getStats(date, lang));
    }

    @GetMapping("/user-summary")
    public PlayerStatsViewService.UserSummaryResponse getSummary(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String authorization,
            @RequestParam String userId) {
        return service.getSummary(authorization, userId);
    }
}
