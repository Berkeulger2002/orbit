package com.bundle.orbit.admin.words;

import com.bundle.orbit.words.WordDocument;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/words")
public class AdminWordController {
    private final AdminWordService service;

    public AdminWordController(AdminWordService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<AdminWordService.WordPageResponse> list(
            @RequestParam(defaultValue = "") String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer tier,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.list(search, status, tier, page, size));
    }

    @PostMapping("/{id}/status")
    public ResponseEntity<WordDocument> setStatus(@PathVariable String id,
                                                  @RequestBody AdminWordService.StatusRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.setStatus(id, request));
    }

    @GetMapping("/{id}/usage")
    public ResponseEntity<AdminWordService.WordUsageResponse> usage(@PathVariable String id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.usage(id));
    }
}