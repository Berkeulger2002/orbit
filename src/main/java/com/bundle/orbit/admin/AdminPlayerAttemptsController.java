package com.bundle.orbit.admin;

import com.bundle.orbit.attempt.AttemptDocument;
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

import java.util.List;

@RestController
@RequestMapping("/api/admin/players")
public class AdminPlayerAttemptsController {

    private final MongoTemplate mongoTemplate;

    public AdminPlayerAttemptsController(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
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

        Query query = new Query(Criteria.where("userId").is(userId));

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