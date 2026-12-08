package com.bundle.orbit.admin.levels;

import com.bundle.orbit.level.LevelDocument;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/levels")
public class AdminStandbyLevelController {
    private final AdminStandbyLevelService service;

    public AdminStandbyLevelController(AdminStandbyLevelService service) {
        this.service = service;
    }

    @GetMapping("/standby")
    public ResponseEntity<AdminStandbyLevelService.StandbyPageResponse> list(
            @RequestParam(defaultValue = "tr") String lang,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.list(lang, page, size));
    }

    @GetMapping("/candidates")
    public ResponseEntity<List<LevelDocument>> candidates(@RequestParam String date) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.candidatesForDate(date));
    }

    @PostMapping("/standby")
    public ResponseEntity<LevelDocument> create(
            @RequestBody CreateStandbyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(service.create(request));
    }

    @PostMapping("/standby/{id}/approve")
    public ResponseEntity<LevelDocument> approve(@PathVariable String id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.approve(id));
    }

    @DeleteMapping("/standby/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}