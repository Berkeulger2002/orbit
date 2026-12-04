package com.bundle.orbit.admin.levels;

import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/levels")
public class AdminLevelCalendarController {

    private final AdminLevelCalendarService calendarService;

    public AdminLevelCalendarController(AdminLevelCalendarService calendarService) {
        this.calendarService = calendarService;
    }

    @GetMapping("/calendar")
    public ResponseEntity<List<AdminLevelCalendarService.CalendarDay>> calendar(
            @RequestParam(defaultValue = "tr") String lang
    ) {
        AdminLevelValidationHelper.requireNonBlank(lang, "Dil kodu zorunludur.");
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(calendarService.next30Days(lang));
    }

    @GetMapping("/alerts")
    public ResponseEntity<AdminLevelCalendarService.AlertSummary> alerts(
            @RequestParam(defaultValue = "tr") String lang
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(calendarService.getAlerts(lang));
    }
}