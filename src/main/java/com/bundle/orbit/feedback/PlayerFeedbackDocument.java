package com.bundle.orbit.feedback;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document(collection = "player-feedback")
@CompoundIndex(
        name = "status_created_at",
        def = "{'status': 1, 'createdAt': -1}"
)
public record PlayerFeedbackDocument(
        @Id String id,
        String userId,
        String date,
        int puzzleId,
        String langCode,
        String message,
        Status status,
        Instant createdAt,
        Instant reviewedAt,
        String reviewedBy
) {
    public enum Status {
        NEW,
        REVIEWED
    }
}