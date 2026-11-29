package com.bundle.orbit.admin;

import com.bundle.orbit.feedback.PlayerFeedbackDocument;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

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
}