package com.bundle.orbit.level;

import java.time.Duration;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/level")
public class LevelController {

    private final LevelService levelService;

    public LevelController(LevelService levelService) {
        this.levelService = levelService;
    }

    @GetMapping("/today")
    public ResponseEntity<LevelPayload> today(
            @RequestParam(defaultValue = "tr") String lang
    ) {
        return createResponse(levelService.today(lang));
    }

    @GetMapping
    public ResponseEntity<LevelPayload> forDate(
            @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate date,

            @RequestParam(defaultValue = "tr")
            String lang
    ) {
        return createResponse(levelService.forDate(date, lang));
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
}