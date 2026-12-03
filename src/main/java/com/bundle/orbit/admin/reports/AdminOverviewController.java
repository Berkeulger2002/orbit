package com.bundle.orbit.admin.reports;

import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/overview")
public class AdminOverviewController {

    private final AdminOverviewService overviewService;

    public AdminOverviewController(AdminOverviewService overviewService) {
        this.overviewService = overviewService;
    }

    @GetMapping("/days")
    public ResponseEntity<List<Map<String, Object>>> days(
            @RequestParam(defaultValue = "tr") String lang
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(overviewService.days(lang));
    }
}
