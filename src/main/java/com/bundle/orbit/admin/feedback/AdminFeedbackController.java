package com.bundle.orbit.admin.feedback;

import com.bundle.orbit.feedback.PlayerFeedbackDocument;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/admin/feedback")
public class AdminFeedbackController {

    private final MongoTemplate mongoTemplate;

    public AdminFeedbackController(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @GetMapping
    public ResponseEntity<FeedbackPage> list(
            @RequestParam(defaultValue = "NEW") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "page en az 0; size 1 ile 100 arasında olmalıdır."
            );
        }

        Query query = new Query();

        if (!"ALL".equalsIgnoreCase(status)) {
            PlayerFeedbackDocument.Status requestedStatus;

            try {
                requestedStatus = PlayerFeedbackDocument.Status.valueOf(
                        status.toUpperCase(Locale.ROOT)
                );
            } catch (IllegalArgumentException exception) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "status NEW, REVIEWED veya ALL olmalıdır."
                );
            }

            query.addCriteria(
                    Criteria.where("status").is(requestedStatus)
            );
        }

        long total = mongoTemplate.count(
                query,
                PlayerFeedbackDocument.class
        );

        query.with(Sort.by(
                        Sort.Order.desc("createdAt"),
                        Sort.Order.desc("_id")
                ))
                .skip((long) page * size)
                .limit(size);

        List<PlayerFeedbackDocument> items = mongoTemplate.find(
                query,
                PlayerFeedbackDocument.class
        );

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new FeedbackPage(items, total, page, size));
    }

    public record FeedbackPage(
            List<PlayerFeedbackDocument> items,
            long total,
            int page,
            int size
    ) {
    }

    @PostMapping("/review")
    public ResponseEntity<PlayerFeedbackDocument> review(
            @RequestBody ReviewRequest request
    ) {
        if (request.id() == null
                || request.id().isBlank()
                || request.id().length() > 256) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Geçerli bir yorum id gereklidir."
            );
        }

        Query query = Query.query(
                Criteria.where("_id").is(request.id())
                        .and("status").is(
                                PlayerFeedbackDocument.Status.NEW
                        )
        );

        Update update = new Update()
                .set("status", PlayerFeedbackDocument.Status.REVIEWED)
                .set("reviewedAt", Instant.now())
                .set("reviewedBy", "admin-panel");

        PlayerFeedbackDocument updated = mongoTemplate.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                PlayerFeedbackDocument.class
        );

        if (updated != null) {
            return noStore(updated);
        }

        PlayerFeedbackDocument existing = mongoTemplate.findById(
                request.id(),
                PlayerFeedbackDocument.class
        );

        if (existing == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Yorum bulunamadı."
            );
        }

        if (existing.status() == PlayerFeedbackDocument.Status.REVIEWED) {
            return noStore(existing);
        }

        throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Yorumun durumu değiştirilemedi."
        );
    }

    private ResponseEntity<PlayerFeedbackDocument> noStore(
            PlayerFeedbackDocument feedback
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(feedback);
    }

    public record ReviewRequest(String id) {
    }

    @GetMapping("/summary")
    public ResponseEntity<FeedbackSummary> summary() {
        long newCount = countByStatus(PlayerFeedbackDocument.Status.NEW);
        long reviewedCount = countByStatus(PlayerFeedbackDocument.Status.REVIEWED);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new FeedbackSummary(newCount, reviewedCount));
    }

    private long countByStatus(PlayerFeedbackDocument.Status status) {
        Query query = new Query(Criteria.where("status").is(status));
        return mongoTemplate.count(query, PlayerFeedbackDocument.class);
    }

    public record FeedbackSummary(
            long newCount,
            long reviewedCount
    ) {
    }
}
