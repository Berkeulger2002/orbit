package com.bundle.orbit.level.web;

import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.RequestHeader;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bundle.orbit.level.LevelPayload;
import com.bundle.orbit.level.service.LevelArchiveService;
import com.bundle.orbit.level.service.LevelService;
import com.bundle.orbit.auth.GuestAuthorizationService;

@RestController
@RequestMapping("/api")
public class LevelController {

    private final LevelService levelService;
    private final LevelArchiveService archiveService;
    private final GuestAuthorizationService authorization;

    public LevelController(LevelService levelService,
            LevelArchiveService archiveService,
            GuestAuthorizationService authorization) {
        this.levelService = levelService;
        this.archiveService = archiveService;
        this.authorization = authorization;
    }

    @GetMapping("/level/today")
    public ResponseEntity<LevelPayload> today(
            @RequestParam(defaultValue = "tr") String lang
    ) {
        return createResponse(levelService.today(lang));
    }

    @GetMapping("/level")
    public ResponseEntity<LevelPayload> forDate(
            @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate date,

            @RequestParam(defaultValue = "tr")
            String lang
    ) {
        return createResponse(levelService.forDate(date, lang));
    }

    @GetMapping("/archive/level")
    public ResponseEntity<LevelPayload> archiveLevel(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false)
            String bearer,
            @RequestParam String userId,
            @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "tr") String lang) {
        authorization.requireSameUser(bearer, userId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(levelService.forArchiveDate(date, lang).level());
    }

    private ResponseEntity<LevelPayload> createResponse(
            LevelService.ServedLevel servedLevel
    ) {
        CacheControl cacheControl = CacheControl
                .maxAge(Duration.ofSeconds(servedLevel.cacheSeconds()))
                .cachePublic()
                .mustRevalidate();

        return ResponseEntity
                .ok()
                .cacheControl(cacheControl)
                .body(servedLevel.level());
    }

    @GetMapping("/archive")
    public ResponseEntity<LevelArchiveService.ArchiveResponse> list(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String bearer,
            @RequestParam String userId,
            @RequestParam(defaultValue = "tr") String lang) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(archiveService.list(bearer, userId, lang));
    }
}
