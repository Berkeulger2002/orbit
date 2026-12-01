package com.bundle.orbit.admin.levels;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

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
        if (request == null || request.date() == null || request.date().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "date zorunludur."
            );
        }

        if (request.langCode() == null || request.langCode().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "langCode zorunludur."
            );
        }

        try {
            LocalDate.parse(request.date());
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "date YYYY-MM-DD biçiminde olmalıdır."
            );
        }

        var result = publicationService.publish(
                request.date(),
                request.langCode(),
                request.emergency(),
                "admin-panel",
                request.standbyId()
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(result);
    }

    public record PublishRequest(
            String date,
            String langCode,
            boolean emergency,
            String standbyId
    ) {
    }
}