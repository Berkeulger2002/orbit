package com.bundle.orbit.level.service;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.server.ResponseStatusException;
import com.bundle.orbit.auth.GuestAuthorizationService;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bundle.orbit.level.LevelPayload;

@RestController
@RequestMapping("/api")
public class LevelController {

    private final LevelService levelService;
    private final MongoTemplate mongo;
    private final GuestAuthorizationService authorization;
    private final Clock clock;

    public LevelController(LevelService levelService, MongoTemplate mongo,
            GuestAuthorizationService authorization) {
        this.levelService = levelService;
        this.mongo = mongo;
        this.authorization = authorization;
        this.clock = Clock.system(java.time.ZoneId.of("Europe/Istanbul"));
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
    public ResponseEntity<ArchiveResponse> list(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String bearer,
            @RequestParam String userId,
            @RequestParam(defaultValue = "tr") String lang) {
        if (!"tr".equals(lang)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Desteklenmeyen dil.");
        }
        authorization.requireSameUser(bearer, userId);

        String today = LocalDate.now(clock).toString();
        Query levelsQuery = Query.query(Criteria.where("langCode").is(lang)
                        .and("status").is("APPROVED").and("date").lte(today))
                .with(Sort.by(Sort.Direction.DESC, "date"));
        levelsQuery.fields().include("date").include("puzzleId");
        List<Document> levels = mongo.find(levelsQuery, Document.class, "level-list");

        Query attemptsQuery = Query.query(Criteria.where("userId").is(userId)
                .and("retryNumber").is(0).and("date").lte(today));
        attemptsQuery.fields().include("date").include("result.status");
        Map<String, String> statusByDate = new HashMap<>();
        for (Document attempt : mongo.find(attemptsQuery, Document.class, "player-runs")) {
            Document result = attempt.get("result", Document.class);
            if (result != null) statusByDate.put(attempt.getString("date"),
                    String.valueOf(result.get("status")));
        }

        List<ArchiveDay> days = new ArrayList<>();
        for (Document level : levels) {
            Object number = level.get("puzzleId");
            if (!(number instanceof Number puzzleId)) continue;
            String date = level.getString("date");
            days.add(new ArchiveDay(date, puzzleId.intValue(),
                    statusByDate.getOrDefault(date, "NOT_STARTED")));
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ArchiveResponse(today, days));
    }

    public record ArchiveDay(String date, int puzzleId, String status) {}
    public record ArchiveResponse(String today, List<ArchiveDay> days) {}
}