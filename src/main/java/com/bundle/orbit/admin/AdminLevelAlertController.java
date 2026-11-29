package com.bundle.orbit.admin;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/levels")
public class AdminLevelAlertController {

    private final AdminLevelAlertService alertService;

    public AdminLevelAlertController(AdminLevelAlertService alertService) {
        this.alertService = alertService;
    }

    @GetMapping("/alerts")
    public ResponseEntity<AdminLevelAlertService.AlertSummary> alerts(
            @RequestParam(defaultValue = "tr") String lang
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(alertService.getAlerts(lang));
    }
}