package com.bundle.orbit.archive;

import com.bundle.orbit.auth.GuestAuthorizationService;
import com.bundle.orbit.level.LevelService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/archive")
public class ArchiveController {
    private final MongoTemplate mongo;
    private final GuestAuthorizationService authorization;
    private final Clock clock;

    public ArchiveController(
            MongoTemplate mongo,
            GuestAuthorizationService authorization
    ) {
        this.mongo = mongo;
        this.authorization = authorization;
        this.clock = Clock.system(java.time.ZoneId.of("Europe/Istanbul"));
    }
    @GetMapping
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

        Query attemptsQuery = Query.query(Criteria.where("userId").is(userId).and("date").lte(today));
        attemptsQuery.fields().include("date").include("status");
        Map<String, String> statusByDate = new HashMap<>();
        for (Document attempt : mongo.find(attemptsQuery, Document.class, "attempts")) {
            statusByDate.put(attempt.getString("date"), String.valueOf(attempt.get("status")));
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
