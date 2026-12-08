package com.bundle.orbit.admin.levels;

import com.bundle.orbit.level.LevelPayload;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/levels")
public class AdminLevelPublicationController {

    private final AdminLevelPublicationService publicationService;

    public AdminLevelPublicationController(
            AdminLevelPublicationService publicationService
    ) {
        this.publicationService = publicationService;
    }

    @PostMapping("/publish")
    public ResponseEntity<AdminLevelPublicationService.PublicationResult> publish(
            @RequestBody PublishRequest request
    ) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Yayın isteği zorunludur.");
        }

        var result = publicationService.publish(
                request.date(),
                request.langCode(),
                request.emergency(),
                AdminLevelValidationHelper.ADMIN_ACTOR,
                request.standbyId()
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(result);
    }

    @PostMapping("/publish-candidate")
    public ResponseEntity<AdminLevelPublicationService.PublicationResult> publishCandidate(
            @RequestBody PublishCandidateRequest request
    ) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Yayın isteği zorunludur.");
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(publicationService.publishCandidate(
                        request.date(),
                        request.emergency(),
                        request.candidate()
                ));
    }

    @PostMapping("/publish-standby")
    public ResponseEntity<AdminLevelPublicationService.PublicationResult> publishStandby(
            @RequestBody PublishStandbyRequest request
    ) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Yayın isteği zorunludur.");
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(publicationService.publishStandby(
                        request.date(),
                        request.emergency(),
                        request.standbyId()
                ));
    }

    @PostMapping("/validate")
    public ResponseEntity<ValidationResponse> validate(@RequestBody LevelPayload candidate) {
        AdminLevelValidationHelper.validateContract(candidate);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new ValidationResponse(true, candidate.par(), candidate.budget()));
    }

    public record PublishRequest(
            String date,
            String langCode,
            boolean emergency,
            String standbyId
    ) {}

    public record PublishCandidateRequest(
            String date,
            boolean emergency,
            CreateStandbyRequest candidate
    ) {}

    public record PublishStandbyRequest(
            String date,
            boolean emergency,
            String standbyId
    ) {}

    public record ValidationResponse(boolean valid, int par, int budget) {}
}