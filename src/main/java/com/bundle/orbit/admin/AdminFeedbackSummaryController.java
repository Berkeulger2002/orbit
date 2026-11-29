package com.bundle.orbit.admin;

import com.bundle.orbit.feedback.PlayerFeedbackDocument;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/feedback")
public class AdminFeedbackSummaryController {

    private final MongoTemplate mongoTemplate;

    public AdminFeedbackSummaryController(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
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