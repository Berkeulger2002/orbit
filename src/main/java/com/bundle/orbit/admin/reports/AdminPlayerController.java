package com.bundle.orbit.admin.reports;

import com.bundle.orbit.attempt.AttemptDocument;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/admin/players")
public class AdminPlayerController {

    private static final String COLLECTION = "user-stats";

    private final MongoTemplate mongoTemplate;

    public AdminPlayerController(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @GetMapping
    public ResponseEntity<PlayersResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "page en az 0; size 1 ile 100 arasında olmalıdır."
            );
        }

        Query query = new Query()
                .with(Sort.by(
                        Sort.Order.desc("solved"),
                        Sort.Order.desc("played"),
                        Sort.Order.asc("userId")
                ))
                .skip((long) page * size)
                .limit(size);

        query.fields()
                .include("userId")
                .include("played")
                .include("solved")
                .include("currentStreak")
                .include("bestStreak")
                .include("lastPlayedDate");

        List<Document> documents =
                mongoTemplate.find(query, Document.class, COLLECTION);

        List<PlayerRow> players = new ArrayList<>();

        for (int i = 0; i < documents.size(); i++) {
            Document document = documents.get(i);

            players.add(new PlayerRow(
                    (long) page * size + i + 1,
                    document.getString("userId"),
                    number(document, "played"),
                    number(document, "solved"),
                    number(document, "currentStreak"),
                    number(document, "bestStreak"),
                    text(document, "lastPlayedDate")
            ));
        }

        long total = mongoTemplate.count(new Query(), COLLECTION);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new PlayersResponse(players, total, page, size));
    }

    private static long number(Document document, String field) {
        Object value = document.get(field);
        return value instanceof Number number ? number.longValue() : 0;
    }

    private static String text(Document document, String field) {
        Object value = document.get(field);
        return value == null ? null : value.toString();
    }

    public record PlayerRow(
            long position,
            String userId,
            long played,
            long solved,
            long currentStreak,
            long bestStreak,
            String lastPlayedDate
    ) {
    }

    public record PlayersResponse(
            List<PlayerRow> players,
            long total,
            int page,
            int size
    ) {
    }

    @GetMapping("/{userId}/attempts")
    public ResponseEntity<PlayerAttemptsPage> attempts(
            @PathVariable String userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        if (userId.isBlank() || userId.length() > 128) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Geçersiz oyuncu kimliği."
            );
        }

        if (page < 0 || size < 1 || size > 50) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Geçersiz sayfa veya sayfa boyutu."
            );
        }

        Query query = new Query(Criteria.where("userId").is(userId)
                .and("retryNumber").is(0));

        long total = mongoTemplate.count(query, AttemptDocument.class);

        query.with(Sort.by(
                Sort.Order.desc("date"),
                Sort.Order.desc("startedAt"),
                Sort.Order.desc("_id")
        ));
        query.skip((long) page * size);
        query.limit(size);

        List<AttemptDocument> items =
                mongoTemplate.find(query, AttemptDocument.class);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new PlayerAttemptsPage(
                        userId, page, size, total, items
                ));
    }

    public record PlayerAttemptsPage(
            String userId,
            int page,
            int size,
            long total,
            List<AttemptDocument> items
    ) {
    }
}
