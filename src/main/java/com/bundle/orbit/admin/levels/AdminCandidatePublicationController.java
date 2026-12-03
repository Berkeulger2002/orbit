package com.bundle.orbit.admin.levels;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/levels")
public class AdminCandidatePublicationController {
    private final AdminCandidatePublicationService service;

    public AdminCandidatePublicationController(AdminCandidatePublicationService service) {
        this.service = service;
    }

    @PostMapping("/publish-candidate")
    public ResponseEntity<AdminLevelPublicationService.PublicationResult> publish(
            @RequestBody PublishCandidateRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.publish(request.date(), request.emergency(),
                        request.candidate()));
    }

    public record PublishCandidateRequest(String date, boolean emergency,
            CreateStandbyRequest candidate) {}

    @PostMapping("/publish-standby")
    public ResponseEntity<AdminLevelPublicationService.PublicationResult> publishStandby(
            @RequestBody PublishStandbyRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.publishStandby(request.date(), request.emergency(),
                        request.standbyId()));
    }

    public record PublishStandbyRequest(String date, boolean emergency,
            String standbyId) {}
}
