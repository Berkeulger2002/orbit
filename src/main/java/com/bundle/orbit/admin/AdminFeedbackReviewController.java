package com.bundle.orbit.admin;

import com.bundle.orbit.feedback.PlayerFeedbackDocument;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

@RestController
@RequestMapping("/api/admin/feedback")
public class AdminFeedbackReviewController {

    private final MongoTemplate mongoTemplate;

    public AdminFeedbackReviewController(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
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
}